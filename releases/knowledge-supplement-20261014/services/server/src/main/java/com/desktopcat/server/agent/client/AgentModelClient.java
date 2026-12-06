package com.desktopcat.server.agent.client;

import com.desktopcat.server.agent.dto.AgentModelRequestDto;
import com.desktopcat.server.agent.dto.AgentModelResponseDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
@Profile("postgres")
public class AgentModelClient {
    private static final Logger log = LoggerFactory.getLogger(AgentModelClient.class);
    private final RestClient client;

    public AgentModelClient(RestClient.Builder builder,
            @Value("${desktop-cat.rag.service-url:http://127.0.0.1:8090}") String url) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(190000);
        client = builder.baseUrl(url).requestFactory(factory).build();
    }

    public AgentModelResponseDto next(AgentModelRequestDto request) {
        try {
            var response = client.post().uri("/internal/agent/next").body(request)
                    .retrieve().body(AgentModelResponseDto.class);
            if (response == null || response.message() == null
                    || !"assistant".equals(response.message().path("role").asText())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent model returned an invalid message.");
            }
            return response;
        } catch (RestClientException exception) {
            log.warn("event=agent_model_failed errorType={}", exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Agent model is unavailable.");
        }
    }
}
