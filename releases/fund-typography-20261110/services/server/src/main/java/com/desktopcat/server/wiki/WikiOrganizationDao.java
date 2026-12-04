package com.desktopcat.server.wiki;

import com.desktopcat.server.wiki.WikiOrganizationModels.*;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WikiOrganizationDao {
    Task task(@Param("userId") long userId, @Param("taskId") String taskId, @Param("lock") boolean lock);
    List<Task> recent(long userId);
    int insert(Task task);
    int addSource(@Param("userId") long userId, @Param("taskId") String taskId, @Param("recordId") long recordId, @Param("version") int version);
    List<SourceSnapshot> sources(@Param("userId") long userId, @Param("taskId") String taskId);
    List<Long> results(@Param("userId") long userId, @Param("taskId") String taskId);
    int addResult(@Param("userId") long userId, @Param("taskId") String taskId, @Param("recordId") long recordId);
    int status(@Param("userId") long userId, @Param("taskId") String taskId, @Param("status") String status, @Param("error") String error);
    int usage(@Param("userId") long userId, @Param("taskId") String taskId, @Param("model") String model,
            @Param("input") Integer input, @Param("output") Integer output);
    Map<String,Object> usageInfo(@Param("userId") long userId, @Param("taskId") String taskId);
    List<SourceOption> options(@Param("userId") long userId, @Param("recordType") String recordType);
    int markCompiled(@Param("userId") long userId, @Param("recordId") long recordId);
    List<Long> lockRecords(@Param("userId") long userId, @Param("ids") List<Long> ids);
}
