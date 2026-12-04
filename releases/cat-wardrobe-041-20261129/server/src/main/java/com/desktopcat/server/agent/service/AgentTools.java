package com.desktopcat.server.agent.service;

import com.desktopcat.server.capture.dto.CaptureArticleDraftRequestDto;
import com.desktopcat.server.capture.dto.CaptureArticleCreateDto;
import com.desktopcat.server.capture.dto.CaptureArticleDraftDto;
import com.desktopcat.server.capture.service.CaptureOrganizationService;
import com.desktopcat.server.reminder.dto.ReminderCreateDto;
import com.desktopcat.server.reminder.service.ReminderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** 工具仅复用现有业务 Service，身份与草稿来自服务端任务检查点。 */
@Service
@Profile("postgres")
public class AgentTools {
    private final CaptureOrganizationService captures;
    private final ReminderService reminders;
    private final ObjectMapper mapper;

    public AgentTools(CaptureOrganizationService captures, ReminderService reminders, ObjectMapper mapper) {
        this.captures = captures;
        this.reminders = reminders;
        this.mapper = mapper;
    }

    public JsonNode execute(long userId, String name, JsonNode args, ObjectNode checkpoint) {
        if (args == null || !args.isObject()) throw invalid("Tool arguments must be an object.");
        return switch (name) {
            case "list_captures" -> mapper.valueToTree(captures.listByDate(userId, date(args)));
            case "classify_captures" -> mapper.valueToTree(captures.classifyDay(userId, date(args)));
            case "draft_capture_article" -> {
                JsonNode ids = args.path("captureIds");
                if (!ids.isArray() || ids.isEmpty()) throw invalid("Capture ids are required.");
                var captureIds = new ArrayList<String>();
                for (JsonNode id : ids) {
                    if (!id.isTextual()) throw invalid("Capture id must be a string.");
                    captureIds.add(id.textValue());
                }
                JsonNode draft = mapper.valueToTree(captures.generateArticleDraft(userId,
                        new CaptureArticleDraftRequestDto(captureIds)));
                checkpoint.set("draft", draft);
                yield draft;
            }
            case "save_capture_article" -> {
                // 同一任务再次调用保存时复用业务回执，避免模型换 call_id 后重复创建。
                if (checkpoint.has("article")) yield checkpoint.get("article");
                if (!checkpoint.has("draft")) throw invalid("Generate an article draft before saving.");
                CaptureArticleDraftDto draft = mapper.convertValue(checkpoint.get("draft"), CaptureArticleDraftDto.class);
                JsonNode article = mapper.valueToTree(captures.saveArticle(userId,
                        new CaptureArticleCreateDto(draft.captureIds(), draft.title(), draft.content(),
                                draft.recordDate(), false)));
                checkpoint.set("article", article);
                yield article;
            }
            case "create_reminder" -> {
                if (checkpoint.has("reminder")) yield checkpoint.get("reminder");
                if (!checkpoint.has("article")) throw invalid("Save the article before creating its reminder.");
                String content = text(args, "content");
                Instant remindAt;
                try { remindAt = Instant.parse(text(args, "remindAt")); }
                catch (DateTimeParseException exception) { throw invalid("Reminder time must be an ISO timestamp with an offset."); }
                JsonNode reminder = mapper.valueToTree(reminders.create(userId, new ReminderCreateDto(content, remindAt)));
                checkpoint.set("reminder", reminder);
                yield reminder;
            }
            default -> throw invalid("Unknown agent tool.");
        };
    }

    public boolean writesBusinessData(String name) {
        return "save_capture_article".equals(name) || "create_reminder".equals(name);
    }

    private LocalDate date(JsonNode args) {
        try { return LocalDate.parse(text(args, "date")); }
        catch (DateTimeParseException exception) { throw invalid("Capture date must use YYYY-MM-DD."); }
    }

    private String text(JsonNode args, String field) {
        JsonNode value = args.get(field);
        if (value == null || !value.isTextual() || value.textValue().isBlank()) {
            throw invalid(field + " is required.");
        }
        return value.textValue();
    }

    private ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
