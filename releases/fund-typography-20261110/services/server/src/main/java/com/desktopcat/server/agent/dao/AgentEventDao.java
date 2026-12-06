package com.desktopcat.server.agent.dao;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AgentEventDao {
    int insert(AgentEventDO event);
    List<AgentEventDO> selectAfter(@Param("userId") long userId, @Param("runId") String runId,
            @Param("afterEventId") long afterEventId);
}
