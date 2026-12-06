package com.desktopcat.server.wiki;

import com.desktopcat.server.wiki.WikiModels.*;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WikiDao {
    List<PageRow> pages(@Param("userId") long userId, @Param("project") String project);
    PageRow page(@Param("userId") long userId, @Param("recordId") long recordId);
    List<PageRow> browsePublicPages(@Param("userId") long userId, @Param("project") String project,
            @Param("query") String query);
    PageRow publicPage(@Param("userId") long userId, @Param("recordId") long recordId);
    List<SourceRow> publicSources(@Param("userId") long userId, @Param("recordId") long recordId);
    int insertPage(@Param("userId") long userId, @Param("recordId") long recordId,
            @Param("project") String project, @Param("slug") String slug, @Param("kind") String kind);
    int updateMetadata(@Param("userId") long userId, @Param("recordId") long recordId,
            @Param("slug") String slug, @Param("kind") String kind);
    boolean pathExists(@Param("userId") long userId, @Param("project") String project,
            @Param("slug") String slug, @Param("exceptId") long exceptId);
    List<SourceRow> sources(@Param("userId") long userId, @Param("recordId") long recordId);
    int deleteSources(@Param("userId") long userId, @Param("recordId") long recordId);
    int deleteMetadata(@Param("userId") long userId, @Param("recordId") long recordId);
    List<Long> unavailablePageIds(@Param("userId") long userId);
    int addSource(@Param("userId") long userId, @Param("recordId") long recordId,
            @Param("sourceId") long sourceId, @Param("version") int version);
    List<SourceOption> sourceOptions(@Param("userId") long userId, @Param("query") String query);
    List<Long> candidates(@Param("userId") long userId, @Param("project") String project);
    boolean visibleRecord(@Param("userId") long userId, @Param("project") String project,
            @Param("recordId") long recordId);
    List<Long> libraryCandidates(@Param("userId") long userId);
    List<Long> scopedCandidates(@Param("userId") long userId, @Param("project") String project,
            @Param("libraryWide") boolean libraryWide, @Param("recordType") String recordType, @Param("compiledOnly") boolean compiledOnly);
    boolean libraryVisibleRecord(@Param("userId") long userId, @Param("recordId") long recordId);
    List<DocumentSummary> libraryDocuments(@Param("userId") long userId, @Param("project") String project,
            @Param("libraryWide") boolean libraryWide, @Param("query") String query,
            @Param("offset") int offset, @Param("limit") int limit);
    int libraryDocumentCount(@Param("userId") long userId, @Param("project") String project,
            @Param("libraryWide") boolean libraryWide, @Param("query") String query);
    int enrollKnowledgeRecord(@Param("userId") long userId, @Param("recordId") long recordId);
    boolean sourceDependsOn(@Param("userId") long userId, @Param("recordId") long recordId,
            @Param("sourceId") long sourceId);
}
