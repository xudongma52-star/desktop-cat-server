package com.desktopcat.server.fund;

import com.desktopcat.server.fund.FundModels.*;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FundDao {
    int ensureDefinition(@Param("code") String code, @Param("name") String name);
    int addWatch(@Param("user") long user, @Param("code") String code);
    List<WatchRow> watches(@Param("user") long user, @Param("code") String code);
    String lockWatch(@Param("user") long user, @Param("code") String code);
    int toggle(@Param("user") long user, @Param("code") String code, @Param("enabled") boolean enabled);
    int remove(@Param("user") long user, @Param("code") String code);
    ReportRow report(@Param("user") long user, @Param("code") String code, @Param("date") LocalDate date);
    List<LocalDate> dates(@Param("user") long user, @Param("code") String code);
    int insertReport(@Param("user") long user, @Param("code") String code, @Param("date") LocalDate date,
            @Param("request") String request, @Param("payload") String payload);
    int updateReport(@Param("user") long user, @Param("code") String code, @Param("date") LocalDate date,
            @Param("version") int version, @Param("request") String request, @Param("payload") String payload);
    int checked(@Param("user") long user, @Param("code") String code, @Param("error") String error);
}
