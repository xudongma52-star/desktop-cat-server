package com.desktopcat.server.reminder.service;

import com.desktopcat.server.reminder.dto.ReminderCompleteDto;
import com.desktopcat.server.reminder.dto.ReminderCreateDto;
import com.desktopcat.server.reminder.dto.ReminderDto;
import com.desktopcat.server.reminder.dto.ReminderUpdateDto;
import java.util.List;

public interface ReminderService {
    ReminderDto create(long userId, ReminderCreateDto request);

    List<ReminderDto> list(long userId, String scope);

    ReminderDto update(long userId, Long reminderId, ReminderUpdateDto request);

    ReminderDto complete(long userId, Long reminderId, ReminderCompleteDto request);

    void delete(long userId, Long reminderId, Integer version);
}
