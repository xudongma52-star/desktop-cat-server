package com.desktopcat.server.knowledge.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;

/** 检索任务及其明确的数据范围；日期按请求发生时的北京时间解析。 */
public record KnowledgeRetrievalPlanDto(
        String mode, String recordType,
        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate startDate,
        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate endDate) {
}
