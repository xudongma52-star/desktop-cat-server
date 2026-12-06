package com.desktopcat.server.reminder.service.impl;

import com.desktopcat.server.events.ReminderChangedEvent;
import com.desktopcat.server.reminder.dao.ReminderDO;
import com.desktopcat.server.reminder.dao.ReminderDao;
import com.desktopcat.server.reminder.dto.ReminderCompleteDto;
import com.desktopcat.server.reminder.dto.ReminderCreateDto;
import com.desktopcat.server.reminder.dto.ReminderDto;
import com.desktopcat.server.reminder.dto.ReminderUpdateDto;
import com.desktopcat.server.reminder.service.ReminderService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** 待办与一次性提醒的业务层实现。 */
@Service
@Profile("postgres")
public class ReminderServiceImpl implements ReminderService {
    private static final Logger log = LoggerFactory.getLogger(ReminderServiceImpl.class);
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    //定义了一个类级别的常量集合，用来保存系统允许的提醒查询范围。
    private static final Set<String> SCOPES = Set.of("TODAY", "PENDING");
    private static final int MAX_CONTENT_LENGTH = 200;
    //定义了一个字符串常量，用来统一表示提醒的“未完成”状态。
    private static final String PENDING = "PENDING";

    private final ReminderDao reminderDao;
    //一个由 Spring 自动注入、只在当前应用内部使用的事件发布器。
    private final ApplicationEventPublisher eventPublisher;

    public ReminderServiceImpl(ReminderDao reminderDao, ApplicationEventPublisher eventPublisher) {
        this.reminderDao = reminderDao;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public ReminderDto create(long userId, ReminderCreateDto request) {
        if (request == null) {
            throw badRequest("Request body is required.");
        }
        String content = validateContent(request.content());
        Instant remindAt = validateRemindAt(request.remindAt());
        ReminderDO reminder = new ReminderDO(
                null, content, remindAt, PENDING, null, 0, null, null);

        reminder.setUserId(userId);
        int insertedRows = reminderDao.insertReminder(reminder);
        if (insertedRows != 1 || reminder.getReminderId() == null) {
            log.error("event=reminder_create_failed userId={} remindAt={} contentLength={}",
                    userId, remindAt, codePointLength(content));
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Reminder could not be created.");
        }

        ReminderDO created = findActiveReminder(userId, reminder.getReminderId());
        log.info("event=reminder_created userId={} reminderId={} remindAt={} status={} contentLength={}",
                userId, created.getReminderId(), created.getRemindAt(), created.getStatus(),
                codePointLength(created.getContent()));
        publishChanged(created, "CREATED");
        return toDto(created);
    }

    @Override
    public List<ReminderDto> list(long userId, String scope) {
        String normalizedScope = normalizeScope(scope);
        String status = null;
        Instant startTime = null;
        Instant endTime = null;
        if ("PENDING".equals(normalizedScope)) {
            status = PENDING;
        } else {
            LocalDate today = LocalDate.now(USER_ZONE);
            startTime = today.atStartOfDay(USER_ZONE).toInstant();
            endTime = today.plusDays(1).atStartOfDay(USER_ZONE).toInstant();
        }
        return reminderDao.selectActiveList(userId, status, startTime, endTime).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional
    public ReminderDto update(long userId, Long reminderId, ReminderUpdateDto request) {
        long normalizedId = validateReminderId(reminderId);
        if (request == null) {
            throw badRequest("Request body is required.");
        }
        int version = validateVersion(request.version());
        ReminderDO current = findActiveReminder(userId, normalizedId);
        ensurePending(current);

        ReminderDO update = new ReminderDO(
                normalizedId,
                validateContent(request.content()),
                validateRemindAt(request.remindAt()),
                PENDING,
                null,
                version,
                null,
                null);
        update.setUserId(userId);
        int updatedRows = reminderDao.updateReminder(update);
        if (updatedRows != 1) {
            resolveWriteFailure(userId, normalizedId, version, true);
        }

        ReminderDO updated = findActiveReminder(userId, normalizedId);
        log.info("event=reminder_updated userId={} reminderId={} remindAt={} versionBefore={} versionAfter={} "
                        + "contentLength={}",
                userId, updated.getReminderId(), updated.getRemindAt(), version, updated.getVersion(),
                codePointLength(updated.getContent()));
        publishChanged(updated, "UPDATED");
        return toDto(updated);
    }

    @Override
    @Transactional
    public ReminderDto complete(long userId, Long reminderId, ReminderCompleteDto request) {
        long normalizedId = validateReminderId(reminderId);
        if (request == null) {
            throw badRequest("Request body is required.");
        }
        int version = validateVersion(request.version());
        ReminderDO current = findActiveReminder(userId, normalizedId);
        ensurePending(current);

        int updatedRows = reminderDao.completeReminder(userId, normalizedId, version);
        if (updatedRows != 1) {
            resolveWriteFailure(userId, normalizedId, version, true);
        }

        ReminderDO completed = findActiveReminder(userId, normalizedId);
        log.info("event=reminder_completed userId={} reminderId={} remindAt={} versionBefore={} versionAfter={}",
                userId, completed.getReminderId(), completed.getRemindAt(), version, completed.getVersion());
        publishChanged(completed, "COMPLETED");
        return toDto(completed);
    }

    @Override
    @Transactional
    public void delete(long userId, Long reminderId, Integer version) {
        long normalizedId = validateReminderId(reminderId);
        int normalizedVersion = validateVersion(version);
        findActiveReminder(userId, normalizedId);

        int updatedRows = reminderDao.logicalDelete(userId, normalizedId, normalizedVersion);
        if (updatedRows != 1) {
            resolveWriteFailure(userId, normalizedId, normalizedVersion, false);
        }
        log.info("event=reminder_deleted userId={} reminderId={} version={}", userId, normalizedId, normalizedVersion);
        eventPublisher.publishEvent(new ReminderChangedEvent(
                userId, normalizedId, normalizedVersion, "DELETED"));
    }

    private void publishChanged(ReminderDO reminder, String action) {
        eventPublisher.publishEvent(new ReminderChangedEvent(
                reminder.getUserId(), reminder.getReminderId(), reminder.getVersion(), action));
    }

    private void resolveWriteFailure(long userId, long reminderId, int expectedVersion, boolean requirePending) {
        ReminderDO latest = reminderDao.selectActiveById(userId, reminderId);
        if (latest == null) {
            throw notFound();
        }
        if (latest.getVersion() != expectedVersion) {
            log.warn("event=reminder_update_conflict reminderId={} requestedVersion={} currentVersion={}",
                    reminderId, expectedVersion, latest.getVersion());
            throw versionConflict();
        }
        if (requirePending && !PENDING.equals(latest.getStatus())) {
            throw badRequest("Only pending reminders can be changed.");
        }
        throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR, "Reminder could not be updated.");
    }

    private ReminderDO findActiveReminder(long userId, long reminderId) {
        ReminderDO reminder = reminderDao.selectActiveById(userId, reminderId);
        if (reminder != null) {
            return reminder;
        }
        log.warn("event=reminder_not_found reminderId={}", reminderId);
        throw notFound();
    }

    private void ensurePending(ReminderDO reminder) {
        if (!PENDING.equals(reminder.getStatus())) {
            throw badRequest("Only pending reminders can be changed.");
        }
    }

    private String normalizeScope(String scope) {
        String normalized = scope == null || scope.isBlank()
                ? "TODAY"
                : scope.trim().toUpperCase(Locale.ROOT);
        if (!SCOPES.contains(normalized)) {
            throw badRequest("Reminder scope must be TODAY or PENDING.");
        }
        return normalized;
    }

    private String validateContent(String content) {
        if (content == null || content.isBlank()) {
            throw badRequest("Reminder content is required.");
        }
        String normalized = content.strip();
        if (codePointLength(normalized) > MAX_CONTENT_LENGTH) {
            throw badRequest("Reminder content must not exceed 200 characters.");
        }
        return normalized;
    }

    private Instant validateRemindAt(Instant remindAt) {
        if (remindAt == null) {
            throw badRequest("Reminder time is required.");
        }
        if (remindAt.isBefore(Instant.now())) {
            throw badRequest("Reminder time must not be in the past.");
        }
        return remindAt;
    }

    private long validateReminderId(Long reminderId) {
        if (reminderId == null) {
            throw badRequest("Reminder id is required.");
        }
        if (reminderId <= 0) {
            throw badRequest("Reminder id must be positive.");
        }
        return reminderId;
    }

    private int validateVersion(Integer version) {
        if (version == null) {
            throw badRequest("Reminder version is required.");
        }
        if (version < 0) {
            throw badRequest("Reminder version must not be negative.");
        }
        return version;
    }

    private ReminderDto toDto(ReminderDO reminder) {
        return new ReminderDto(
                reminder.getReminderId(), reminder.getContent(), reminder.getRemindAt(),
                reminder.getStatus(), reminder.getCompletedAt(), reminder.getVersion(),
                reminder.getCreatedAt(), reminder.getUpdatedAt());
    }

    private int codePointLength(String value) {
        return value.codePointCount(0, value.length());
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder was not found.");
    }

    private ResponseStatusException versionConflict() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT, "Reminder has been updated. Refresh and try again.");
    }
}
