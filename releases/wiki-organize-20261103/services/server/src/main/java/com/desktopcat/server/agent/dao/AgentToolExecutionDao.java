package com.desktopcat.server.agent.dao;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AgentToolExecutionDao {
    int insert(AgentToolExecutionDO execution);
    List<AgentToolExecutionDO> selectByRunId(@Param("userId") long userId, @Param("runId") String runId);
    int updateResult(AgentToolExecutionDO execution);
}
