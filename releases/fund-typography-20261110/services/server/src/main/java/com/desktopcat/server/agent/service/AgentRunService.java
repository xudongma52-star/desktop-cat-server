package com.desktopcat.server.agent.service;

import com.desktopcat.server.agent.client.AgentModelClient;
import com.desktopcat.server.agent.dao.AgentEventDO;
import com.desktopcat.server.agent.dao.AgentEventDao;
import com.desktopcat.server.agent.dao.AgentRunDO;
import com.desktopcat.server.agent.dao.AgentRunDao;
import com.desktopcat.server.agent.dao.AgentToolExecutionDO;
import com.desktopcat.server.agent.dao.AgentToolExecutionDao;
import com.desktopcat.server.agent.dto.AgentModelRequestDto;
import com.desktopcat.server.agent.dto.AgentRunDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Java 管理任务事实；模型只返回下一条消息，写工具和执行回执在同一事务提交。 */
@Service
@Profile("postgres")
public class AgentRunService {
    private static final Logger log = LoggerFactory.getLogger(AgentRunService.class);
    private static final Set<String> ACTIVE = Set.of("QUEUED", "RUNNING");
    private final AgentRunDao runs;
    private final AgentToolExecutionDao executions;
    private final AgentEventDao events;
    private final AgentModelClient model;
    private final AgentTools tools;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher publisher;
    private final TransactionTemplate transaction;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<String> active = ConcurrentHashMap.newKeySet();

    public AgentRunService(AgentRunDao runs, AgentToolExecutionDao executions, AgentEventDao events,
            AgentModelClient model, AgentTools tools, ObjectMapper mapper,
            ApplicationEventPublisher publisher, PlatformTransactionManager transactionManager) {
        this.runs = runs; this.executions = executions; this.events = events;
        this.model = model; this.tools = tools; this.mapper = mapper; this.publisher = publisher;
        transaction = new TransactionTemplate(transactionManager);
    }

    public AgentRunDto create(long userId, String instruction) {
        String normalized = instruction(instruction);
        String runId = UUID.randomUUID().toString();
        active.add(runId);
        try {
            transaction.executeWithoutResult(status -> {
                var run = new AgentRunDO();
                run.setRunId(runId); run.setUserId(userId); run.setInstruction(normalized);
                run.setStatus("QUEUED"); run.setVersion(0);
                run.setMessagesJson(mapper.createArrayNode().add(message("user", normalized)).toString());
                run.setCheckpointJson("{}"); run.setResultJson("{}");
                requireChanged(runs.insert(run));
                event(run, "run.queued", mapper.createObjectNode().put("status", "QUEUED"));
            });
            workers.submit(() -> execute(userId, runId));
            log.info("event=agent_run_created userId={} runId={}", userId, runId);
            return dto(require(userId, runId));
        } catch (RuntimeException exception) {
            active.remove(runId);
            throw exception;
        }
    }

    public AgentRunDto get(long userId, String runId) {
        var run = require(userId, runId);
        if (ACTIVE.contains(run.getStatus()) && !active.contains(runId)) {
            // 一期不自动重放中断调用：保留已完成回执，明确报告重启中断，避免重复副作用。
            fail(userId, runId, "Task was interrupted by a server restart. Completed actions are preserved.");
            run = require(userId, runId);
        }
        return dto(run);
    }

    public List<AgentRunDto> list(long userId) {
        return runs.selectRecent(userId).stream().map(run -> get(userId, run.getRunId())).toList();
    }

    public AgentRunDto input(long userId, String runId, String input) {
        String normalized = instruction(input);
        // 先校验归属，再领取本次 worker，越权请求不能改变其他用户任务的进程状态。
        var existing = require(userId, runId);
        if (!"WAITING_USER".equals(existing.getStatus())) throw conflict("Task is not waiting for input.");
        if (!active.add(runId)) throw conflict("Task is already running.");
        try {
            transaction.executeWithoutResult(status -> {
                var run = require(userId, runId);
                if (!"WAITING_USER".equals(run.getStatus())) throw conflict("Task is not waiting for input.");
                ArrayNode messages = messages(run);
                messages.add(message("user", normalized));
                run.setMessagesJson(messages.toString()); run.setStatus("QUEUED"); run.setError(null);
                save(run);
                event(run, "run.queued", mapper.createObjectNode().put("status", "QUEUED"));
            });
            workers.submit(() -> execute(userId, runId));
            return dto(require(userId, runId));
        } catch (RuntimeException exception) {
            active.remove(runId);
            throw exception;
        }
    }

    public AgentRunDto cancel(long userId, String runId) {
        transaction.executeWithoutResult(status -> {
            var run = require(userId, runId);
            if (!ACTIVE.contains(run.getStatus()) && !"WAITING_USER".equals(run.getStatus())) return;
            run.setStatus("CANCELLED"); save(run);
            event(run, "run.finished", mapper.createObjectNode().put("status", "CANCELLED"));
        });
        return dto(require(userId, runId));
    }

    public AgentRunDO require(long userId, String runId) {
        try { UUID.fromString(runId); }
        catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Task id is invalid.");
        }
        var run = runs.selectById(userId, runId);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task was not found.");
        return run;
    }

    private void execute(long userId, String runId) {
        try {
            transaction.executeWithoutResult(status -> {
                var run = require(userId, runId);
                if (!"QUEUED".equals(run.getStatus())) return;
                run.setStatus("RUNNING"); save(run);
                event(run, "run.started", mapper.createObjectNode().put("status", "RUNNING"));
            });
            while (!Thread.currentThread().isInterrupted()) {
                var run = require(userId, runId);
                if (!"RUNNING".equals(run.getStatus())) return;
                var history = new ArrayList<JsonNode>();
                messages(run).forEach(history::add);
                var response = model.next(new AgentModelRequestDto(history, Instant.now().toString()));
                boolean accepted = Boolean.TRUE.equals(transaction.execute(status -> {
                    var current = require(userId, runId);
                    if (!"RUNNING".equals(current.getStatus())) return false;
                    ArrayNode messages = messages(current);
                    messages.add(response.message()); current.setMessagesJson(messages.toString()); save(current);
                    var payload = mapper.createObjectNode().put("model", response.model());
                    payload.set("usage", response.usage());
                    event(current, "model.completed", payload);
                    return true;
                }));
                if (!accepted) return;
                JsonNode calls = response.message().path("tool_calls");
                if (!calls.isArray() || calls.isEmpty()) {
                    finish(userId, runId, response.message().path("content").asText(""));
                    return;
                }
                for (JsonNode call : calls) {
                    if (!"RUNNING".equals(require(userId, runId).getStatus())) return;
                    executeTool(userId, runId, call);
                }
            }
        } catch (RuntimeException exception) {
            log.warn("event=agent_run_failed userId={} runId={} errorType={}", userId, runId,
                    exception.getClass().getSimpleName());
            fail(userId, runId, reason(exception));
        } finally { active.remove(runId); }
    }

    private void executeTool(long userId, String runId, JsonNode call) {
        String callId = call.path("id").asText();
        String name = call.path("function").path("name").asText();
        if (callId.isBlank() || name.isBlank()) throw conflict("Model returned an invalid tool call.");
        JsonNode args = json(call.path("function").path("arguments").asText("{}"));
        for (var previous : executions.selectByRunId(userId, runId)) {
            if (!callId.equals(previous.getToolCallId())) continue;
            if (!name.equals(previous.getToolName()) || !args.equals(json(previous.getArgumentsJson()))) {
                throw conflict("Tool call id was reused with different arguments.");
            }
            if (!"SUCCEEDED".equals(previous.getStatus())) throw conflict("Tool call did not complete successfully.");
            transaction.executeWithoutResult(status -> {
                var run = require(userId, runId);
                if (!"RUNNING".equals(run.getStatus())) return;
                addToolMessage(run, callId, json(previous.getResultJson())); save(run);
            });
            return;
        }
        var execution = new AgentToolExecutionDO();
        execution.setExecutionId(UUID.randomUUID().toString()); execution.setRunId(runId);
        execution.setUserId(userId); execution.setToolCallId(callId); execution.setToolName(name);
        execution.setArgumentsJson(args.toString()); execution.setStatus("RUNNING");
        transaction.executeWithoutResult(status -> {
            requireChanged(executions.insert(execution));
            event(require(userId, runId), "tool.started", mapper.createObjectNode().put("tool", name));
        });
        long started = System.nanoTime();
        try {
            if (tools.writesBusinessData(name)) {
                transaction.executeWithoutResult(status -> {
                    var run = requireRunning(userId, runId);
                    ObjectNode checkpoint = (ObjectNode) json(run.getCheckpointJson());
                    JsonNode result = tools.execute(userId, name, args, checkpoint);
                    completeTool(run, execution, result, checkpoint);
                });
            } else {
                var run = requireRunning(userId, runId);
                ObjectNode checkpoint = (ObjectNode) json(run.getCheckpointJson());
                JsonNode result = tools.execute(userId, name, args, checkpoint);
                transaction.executeWithoutResult(status -> completeTool(requireRunning(userId, runId), execution, result, checkpoint));
            }
            log.info("event=agent_tool_completed userId={} runId={} tool={} durationMs={}",
                    userId, runId, name, (System.nanoTime() - started) / 1000000);
        } catch (RuntimeException exception) {
            transaction.executeWithoutResult(status -> {
                var run = require(userId, runId);
                var result = mapper.createObjectNode().put("status", "FAILED").put("message", reason(exception));
                execution.setStatus("FAILED"); execution.setResultJson(result.toString());
                requireChanged(executions.updateResult(execution));
                if ("RUNNING".equals(run.getStatus())) {
                    addToolMessage(run, callId, result); save(run);
                    event(run, "tool.failed", mapper.createObjectNode().put("tool", name).set("result", result));
                }
            });
            log.warn("event=agent_tool_failed userId={} runId={} tool={} errorType={}",
                    userId, runId, name, exception.getClass().getSimpleName());
        }
    }

    private void completeTool(AgentRunDO run, AgentToolExecutionDO execution, JsonNode data, ObjectNode checkpoint) {
        var result = mapper.createObjectNode().put("status", "SUCCEEDED").set("data", data);
        execution.setStatus("SUCCEEDED"); execution.setResultJson(result.toString());
        requireChanged(executions.updateResult(execution));
        addToolMessage(run, execution.getToolCallId(), result);
        run.setCheckpointJson(checkpoint.toString()); run.setResultJson(artifacts(checkpoint).toString());
        save(run);
        event(run, "tool.completed", mapper.createObjectNode().put("tool", execution.getToolName()).set("result", result));
    }

    private void finish(long userId, String runId, String content) {
        if (content.isBlank()) throw conflict("Agent model returned an empty reply.");
        transaction.executeWithoutResult(status -> {
            var run = require(userId, runId);
            if (!"RUNNING".equals(run.getStatus())) return;
            JsonNode checkpoint = json(run.getCheckpointJson());
            // 一期验收目标固定为文章和提醒，缺任一成果时等待补充，不能声称闭环已完成。
            run.setStatus(checkpoint.has("article") && checkpoint.has("reminder") ? "SUCCEEDED" : "WAITING_USER");
            run.setResultJson(artifacts(checkpoint).put("message", content).toString()); save(run);
            event(run, "run.finished", mapper.createObjectNode().put("status", run.getStatus()).put("message", content));
            log.info("event=agent_run_finished userId={} runId={} status={}", userId, runId, run.getStatus());
        });
    }

    private void fail(long userId, String runId, String error) {
        transaction.executeWithoutResult(status -> {
            var run = require(userId, runId);
            if (!ACTIVE.contains(run.getStatus())) return;
            run.setStatus("FAILED"); run.setError(error); save(run);
            event(run, "run.finished", mapper.createObjectNode().put("status", "FAILED").put("message", error));
        });
    }

    private AgentRunDO requireRunning(long userId, String runId) {
        var run = require(userId, runId);
        if (!"RUNNING".equals(run.getStatus())) throw conflict("Task is no longer running.");
        return run;
    }

    private void addToolMessage(AgentRunDO run, String callId, JsonNode result) {
        ArrayNode messages = messages(run);
        messages.add(message("tool", result.toString()).put("tool_call_id", callId));
        run.setMessagesJson(messages.toString());
    }

    private ObjectNode artifacts(JsonNode checkpoint) {
        ObjectNode result = mapper.createObjectNode();
        for (String name : List.of("draft", "article", "reminder")) {
            if (checkpoint.has(name)) result.set(name, checkpoint.get(name));
        }
        return result;
    }

    private void event(AgentRunDO run, String type, JsonNode payload) {
        var event = new AgentEventDO();
        event.setUserId(run.getUserId()); event.setRunId(run.getRunId()); event.setType(type);
        event.setPayloadJson(payload.toString()); event.setCreatedAt(Instant.now());
        requireChanged(events.insert(event)); publisher.publishEvent(event);
    }

    private void save(AgentRunDO run) {
        requireChanged(runs.update(run)); run.setVersion(run.getVersion() + 1);
    }

    private AgentRunDto dto(AgentRunDO run) {
        return new AgentRunDto(run.getRunId(), run.getInstruction(), run.getStatus(), json(run.getResultJson()),
                run.getError(), run.getCreatedAt(), run.getUpdatedAt());
    }

    private ArrayNode messages(AgentRunDO run) { return (ArrayNode) json(run.getMessagesJson()); }
    private ObjectNode message(String role, String content) { return mapper.createObjectNode().put("role", role).put("content", content); }
    private JsonNode json(String value) {
        try { return mapper.readTree(value); }
        catch (JsonProcessingException exception) { throw conflict("Agent protocol data is invalid."); }
    }
    private String instruction(String text) {
        if (text == null || text.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Instruction is required.");
        return text.strip();
    }
    private void requireChanged(int rows) { if (rows != 1) throw conflict("Task changed. Refresh and try again."); }
    private ResponseStatusException conflict(String reason) { return new ResponseStatusException(HttpStatus.CONFLICT, reason); }
    private String reason(RuntimeException exception) {
        return exception instanceof ResponseStatusException response ? response.getReason() : "Task execution failed. Completed actions are preserved.";
    }
    @PreDestroy void close() { workers.shutdownNow(); }
}
