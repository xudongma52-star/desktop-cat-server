package com.desktopcat.server.events;

/** 提醒事务提交后发送给所属用户客户端的变更摘要。 */
public record ReminderChangedEvent(long userId, long reminderId, int version, String action) {
}
