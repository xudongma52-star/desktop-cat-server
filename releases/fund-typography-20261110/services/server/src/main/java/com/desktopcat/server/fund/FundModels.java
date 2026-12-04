package com.desktopcat.server.fund;

import java.time.Instant;
import java.time.LocalDate;

public final class FundModels {
    private FundModels() { }
    public record WatchRow(String fundCode, String name, boolean enabled, Instant createdAt,
            String lastError, Instant lastCheckedAt, LocalDate reportDate, Integer version,
            String summary, String fundType, Instant publishedAt) { }
    public record ReportRow(String fundCode, LocalDate reportDate, int version, String requestId,
            String payload, Instant updatedAt) { }
    public record AddWatch(String fundCode, String name) { }
    public record ToggleWatch(Boolean enabled) { }
}
