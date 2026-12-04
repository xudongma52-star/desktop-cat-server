package com.desktopcat.server.agent.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

public record AgentRunDto(String runId, String instruction, String status,
        JsonNode result, String error, Instant createdAt, Instant updatedAt) { }
