package com.desktopcat.server.agent.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** 保留供应商完整 assistant 消息，包含继续工具调用所需的协议字段。 */
public record AgentModelResponseDto(JsonNode message, JsonNode usage, String model) { }
