package com.desktopcat.server.agent.service;

import com.desktopcat.server.agent.dao.AgentEventDO;
import com.desktopcat.server.agent.dao.AgentEventDao;
import com.desktopcat.server.agent.dto.AgentEventDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 与业务广播分开，订阅者始终绑定用户和任务；事件以数据库回执为准。 */
@Component
@Profile("postgres")
public class AgentEventStream {
    private final AgentEventDao events;
    private final ObjectMapper mapper;
    private final Map<String, Subscriber> subscribers = new ConcurrentHashMap<>();

    public AgentEventStream(AgentEventDao events, ObjectMapper mapper) {
        this.events = events;
        this.mapper = mapper;
    }

    public synchronized SseEmitter subscribe(long userId, String runId, long after) {
        var emitter = new SseEmitter(0L);
        var id = UUID.randomUUID().toString();
        var subscriber = new Subscriber(userId, runId, emitter, after);
        subscribers.put(id, subscriber);
        emitter.onCompletion(() -> subscribers.remove(id));
        emitter.onTimeout(() -> subscribers.remove(id));
        emitter.onError(error -> subscribers.remove(id));
        // 锁覆盖注册和补取：并发提交的事件只会补取或推送一次。
        var history = events.selectAfter(userId, runId, subscriber.lastEventId);
        while (!history.isEmpty() && subscribers.containsKey(id)) {
            for (var event : history) send(id, subscriber, event);
            if (history.size() < 200) break;
            history = events.selectAfter(userId, runId, subscriber.lastEventId);
        }
        return emitter;
    }

    @TransactionalEventListener
    public synchronized void committed(AgentEventDO event) {
        subscribers.forEach((id, subscriber) -> {
            if (subscriber.userId == event.getUserId() && subscriber.runId.equals(event.getRunId())) {
                send(id, subscriber, event);
            }
        });
    }

    @Scheduled(fixedDelay = 25000)
    void heartbeat() {
        subscribers.forEach((id, subscriber) -> {
            try { subscriber.emitter.send(SseEmitter.event().comment("keepalive")); }
            catch (IOException | IllegalStateException exception) { subscribers.remove(id); }
        });
    }

    private void send(String id, Subscriber subscriber, AgentEventDO event) {
        if (event.getEventId() <= subscriber.lastEventId) return;
        try {
            var dto = new AgentEventDto(event.getEventId(), event.getType(),
                    mapper.readTree(event.getPayloadJson()), event.getCreatedAt());
            subscriber.emitter.send(SseEmitter.event().id(event.getEventId().toString()).name("agent.event").data(dto));
            subscriber.lastEventId = event.getEventId();
        } catch (IOException | IllegalStateException exception) { subscribers.remove(id); }
    }

    private static final class Subscriber {
        final long userId;
        final String runId;
        final SseEmitter emitter;
        long lastEventId;
        Subscriber(long userId, String runId, SseEmitter emitter, long lastEventId) {
            this.userId = userId; this.runId = runId; this.emitter = emitter; this.lastEventId = lastEventId;
        }
    }
}
