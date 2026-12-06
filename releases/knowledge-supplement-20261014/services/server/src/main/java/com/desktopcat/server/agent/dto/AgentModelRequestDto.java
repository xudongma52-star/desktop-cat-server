package com.desktopcat.server.agent.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

public record AgentModelRequestDto(List<JsonNode> messages, String serverTime) { }
