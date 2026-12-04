package com.desktopcat.server.knowledge.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;

/** Java 已校验归属和可见性的来源；普通检索只传元数据，总结才携带完整正文。 */
public record RagSourceDto(
        long documentId, String title, String recordType,
        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate recordDate, String content) {
}
