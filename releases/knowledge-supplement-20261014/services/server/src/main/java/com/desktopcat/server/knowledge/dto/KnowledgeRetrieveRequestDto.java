package com.desktopcat.server.knowledge.dto;

/** 用户提交给个人知识库的检索问题。 */
public record KnowledgeRetrieveRequestDto(String question, String answerModel, Boolean allowFallback) {
    public KnowledgeRetrieveRequestDto(String question) {
        this(question, null, null);
    }
}
