package com.desktopcat.server.agent.dao;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AgentRunDao {
    int insert(AgentRunDO run);
    AgentRunDO selectById(@Param("userId") long userId, @Param("runId") String runId);
    List<AgentRunDO> selectRecent(@Param("userId") long userId);
    int update(AgentRunDO run);
}
