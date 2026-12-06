package com.desktopcat.server.agent.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

public record AgentEventDto(long eventId, String type, JsonNode payload, Instant createdAt) { }
