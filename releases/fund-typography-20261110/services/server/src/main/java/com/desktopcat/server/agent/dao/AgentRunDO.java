package com.desktopcat.server.agent.dao;

import java.time.Instant;

/** Agent 运行数据；用户身份由服务端注入。 */
public class AgentRunDO {
    private String runId;
    private Long userId;
    private String instruction;
    private String status;
    private String messagesJson;
    private String checkpointJson;
    private String resultJson;
    private String error;
    private Integer version;
    private Instant createdAt;
    private Instant updatedAt;

    public String getRunId() { return runId; }
    public void setRunId(String runId) { this.runId = runId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getInstruction() { return instruction; }
    public void setInstruction(String instruction) { this.instruction = instruction; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMessagesJson() { return messagesJson; }
    public void setMessagesJson(String messagesJson) { this.messagesJson = messagesJson; }
    public String getCheckpointJson() { return checkpointJson; }
    public void setCheckpointJson(String checkpointJson) { this.checkpointJson = checkpointJson; }
    public String getResultJson() { return resultJson; }
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
