package com.desktopcat.server.wiki;

import java.time.Instant;
import java.util.List;

/** Wiki-specific metadata only; document bodies remain personal records. */
public final class WikiModels {
    private WikiModels() { }

    public record PageRow(long recordId, String project, String slug, String kind,
            String title, String content, boolean shared, int version, Instant updatedAt,
            boolean stale, boolean blocked, boolean compiled, String recordType) { }
    public record SourceRow(long recordId, String title, int sourceVersion, int currentVersion,
            boolean available) { }
    public record PageDetail(PageRow page, List<SourceRow> sources) { }
    public record SavePage(String project, String slug, String kind, String title, String content,
            Boolean shared, Integer version, List<Long> sourceIds) { }
    public record SourceOption(long recordId, String title, String excerpt, int version) { }
    public record TokenRow(String tokenId, String name, String project, String tokenPrefix,
            Instant createdAt, Instant expiresAt, Instant revokedAt, boolean libraryWide, boolean writable) {
        public TokenRow(String tokenId, String name, String project, String tokenPrefix,
                Instant createdAt, Instant expiresAt, Instant revokedAt) {
            this(tokenId, name, project, tokenPrefix, createdAt, expiresAt, revokedAt, false, false);
        }
    }
    public record CreateToken(String name, String project, Integer days, Boolean libraryWide, Boolean writable) {
        public CreateToken(String name, String project, Integer days) { this(name, project, days, false, false); }
    }
    public record IssuedToken(String token, TokenRow credential) { }
    public record Access(long userId, String project, String tokenId, boolean libraryWide, boolean writable) {
        public Access(long userId, String project, String tokenId) { this(userId, project, tokenId, false, false); }
    }
    public record DocumentSummary(long recordId, String title, String excerpt, int version, Instant updatedAt) { }
    public record SearchRequest(String project, String query, String recordType, Boolean compiledOnly) { }
}
