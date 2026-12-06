package com.desktopcat.server.knowledge.dto;

/** A transient answer update; only the completed answer is persisted. */
public record KnowledgeStreamEventDto(String type, String text, String model, boolean fallbackUsed) { }
