package com.desktopcat.server.knowledge.dto;

import java.util.List;

/** 只传用户和记录 ID；Python 在索引时重新检查归属、版本和检索开关。 */
public record RagIndexRequestDto(long userId, List<Long> documentIds) {
}
