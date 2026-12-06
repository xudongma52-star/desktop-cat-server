package com.desktopcat.server.wiki;

import com.desktopcat.server.knowledge.client.RagServiceClient;
import com.desktopcat.server.knowledge.dto.RagRetrieveRequestDto;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class WikiSearchService {
    private final WikiDao dao;
    private final WikiService wiki;
    private final RagServiceClient rag;
    private final String publicUrl;

    public WikiSearchService(WikiDao dao, WikiService wiki, RagServiceClient rag,
            @Value("${desktop-cat.wiki.public-url:http://127.0.0.1:5173}") String publicUrl) {
        this.dao = dao; this.wiki = wiki; this.rag = rag;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    public Map<String,Object> search(long userId, String project, String query) {
        return search(new WikiModels.Access(userId, project, ""), query);
    }

    public Map<String,Object> search(WikiModels.Access access, String query) {
        return search(access,query,null,false);
    }

    public Map<String,Object> search(WikiModels.Access access, String query, String recordType, boolean compiledOnly) {
        long userId = access.userId();
        String project = access.project();
        String normalizedProject = WikiService.project(project);
        if (query == null || query.isBlank() || query.codePointCount(0, query.length()) > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入 1 至 500 个字符的搜索词。");
        }
        var ids = recordType!=null || compiledOnly ? dao.scopedCandidates(userId,normalizedProject,access.libraryWide(),recordType,compiledOnly)
                : access.libraryWide() ? dao.libraryCandidates(userId) : dao.candidates(userId, normalizedProject);
        if (ids.isEmpty()) return Map.of("matches", List.of(), "searchableRecordCount", 0);
        var result = rag.retrieve(new RagRetrieveRequestDto(userId, query.trim(), 5, ids, List.of(), null,
                null, List.of(), "auto", false, false));
        var matches = new ArrayList<Map<String,Object>>();
        for (var match : result.matches()) {
            if (!ids.contains(match.documentId())) continue;
            try {
                // Recheck current permission after the potentially slow retrieval call.
                if (access.libraryWide() && !dao.libraryVisibleRecord(userId, match.documentId())) continue;
                var record = access.libraryWide() ? wiki.libraryDocument(userId, match.documentId())
                        : wiki.externalDocument(userId, normalizedProject, match.documentId());
                matches.add(Map.of("recordId", record.recordId(), "title", Objects.toString(record.title(), "未命名文章"),
                        "content", match.content(), "score", match.score(), "version", record.version(),
                        "url", documentUrl(userId, record.recordId())));
            } catch (ResponseStatusException exception) {
                if (exception.getStatusCode() != HttpStatus.NOT_FOUND) throw exception;
            }
        }
        return Map.of("matches", matches, "searchableRecordCount", ids.size());
    }

    public String documentUrl(long userId, long id) {
        return publicUrl + "/knowledge?doc=" + id;
    }

    public String recordUrl(long id) { return publicUrl + "/records/" + id; }
}
