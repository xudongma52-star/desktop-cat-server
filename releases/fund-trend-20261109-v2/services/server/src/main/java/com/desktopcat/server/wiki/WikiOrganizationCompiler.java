package com.desktopcat.server.wiki;

import com.desktopcat.server.wiki.WikiOrganizationModels.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("postgres")
public class WikiOrganizationCompiler {
    private final RestClient client;
    public WikiOrganizationCompiler(RestClient.Builder builder,
            @Value("${desktop-cat.rag.service-url:http://127.0.0.1:8090}") String url, ObjectMapper mapper) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000); factory.setReadTimeout(125000);
        client = builder.baseUrl(url).requestFactory(factory).defaultStatusHandler(status -> status.isError(), (request, response) -> {
            String body = new String(response.getBody().readNBytes(4000), StandardCharsets.UTF_8);
            String reason;
            try { reason = mapper.readTree(body).path("detail").asText(body); }
            catch (Exception invalidJson) { reason = body; }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "豆包整理失败（HTTP " + response.getStatusCode().value() + "）：" + reason);
        }).build();
    }
    public Compilation compile(Input input) {
        try {
            var result = client.post().uri("/internal/wiki/organize").body(input).retrieve().body(Compilation.class);
            if (result == null || result.pages() == null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"豆包返回的整理结果为空。");
            return result;
        } catch (ResponseStatusException error) { throw error; }
        catch (RestClientException error) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"整理服务连接失败：" + error.getMessage(),error);
        }
    }
}
