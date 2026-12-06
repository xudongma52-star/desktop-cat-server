package com.desktopcat.server.record.dto;

/** 客户端当前看到的文章版本，用于整组改名时检测并发编辑。 */
public record PersonalRecordVersionDto(Long recordId, Integer version) {
}
