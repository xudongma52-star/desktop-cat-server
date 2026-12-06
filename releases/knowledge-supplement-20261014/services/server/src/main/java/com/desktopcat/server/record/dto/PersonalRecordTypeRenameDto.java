package com.desktopcat.server.record.dto;

import java.util.List;

/** 修改已有写作类型，同步移动该类型下的全部未删除文章。 */
public record PersonalRecordTypeRenameDto(
        String sourceType, String targetType, List<PersonalRecordVersionDto> records) {
}
