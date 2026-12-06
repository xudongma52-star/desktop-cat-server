package com.desktopcat.server.events;

/** 文章事务提交后通知知识索引更新，不在事件中携带私人正文。 */
public record RecordKnowledgeChangedEvent(long userId, long recordId) {
}
