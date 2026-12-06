package com.desktopcat.server.knowledge.dto;

/** 一轮知识问答完成后的对话与两条新消息。 */
public record KnowledgeChatResponseDto(
        KnowledgeChatSummaryDto chat,
        KnowledgeMessageDto userMessage,
        KnowledgeMessageDto assistantMessage,
        String answerModel,
        boolean fallbackUsed) {
    public KnowledgeChatResponseDto(KnowledgeChatSummaryDto chat,
            KnowledgeMessageDto userMessage, KnowledgeMessageDto assistantMessage) {
        this(chat, userMessage, assistantMessage, null, false);
    }
}
