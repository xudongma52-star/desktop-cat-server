package com.desktopcat.server.wiki;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class WikiOrganizationModels {
    private WikiOrganizationModels() { }
    public record Request(String mode, String recordType, String topic, List<Long> sourceIds, Long targetId) { }
    public record Task(String taskId, long userId, String mode, String recordType, String topic, String status,
            Long targetId, Integer targetVersion, String error, Instant createdAt, Instant updatedAt) { }
    public record SourceSnapshot(long recordId, int version) { }
    public record Source(long recordId, String title, int version, String content) { }
    public record SourceOption(long recordId, String title, String recordType, int version, int characters,
            boolean needsOrganization) { }
    public record TaskDetail(Task task, List<SourceSnapshot> sources, List<Long> resultIds, String instruction,
            Map<String,Object> usage) { }
    public record Draft(Long recordId, Integer version, String title, String kind, String content, List<Long> sourceIds) { }
    public record Completion(List<Draft> pages) { }
    public record Compilation(List<Draft> pages, String model, Map<String,Integer> usage) { }
    public record Input(String topic, String recordType, List<Source> sources, Source existingPage) { }
}
