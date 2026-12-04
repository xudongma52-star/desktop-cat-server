package com.desktopcat.server.agent.controller;

import com.desktopcat.server.agent.dto.AgentRunDto;
import com.desktopcat.server.agent.dto.AgentRunRequestDto;
import com.desktopcat.server.agent.service.AgentEventStream;
import com.desktopcat.server.agent.service.AgentRunService;
import com.desktopcat.server.identity.application.CurrentUserService;
import java.security.Principal;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Profile("postgres")
@RequestMapping("/api/agent/runs")
public class AgentController {
    private final AgentRunService runs;
    private final AgentEventStream events;
    private final CurrentUserService users;

    public AgentController(AgentRunService runs, AgentEventStream events, CurrentUserService users) {
        this.runs = runs; this.events = events; this.users = users;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AgentRunDto create(@RequestBody(required = false) AgentRunRequestDto request, Principal principal) {
        return runs.create(user(principal), request == null ? null : request.instruction());
    }

    @GetMapping
    public ResponseEntity<List<AgentRunDto>> list(Principal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(runs.list(user(principal)));
    }

    @GetMapping("/{runId}")
    public ResponseEntity<AgentRunDto> get(@PathVariable String runId, Principal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(runs.get(user(principal), runId));
    }

    @PostMapping("/{runId}/input")
    public AgentRunDto input(@PathVariable String runId,
            @RequestBody(required = false) AgentRunRequestDto request, Principal principal) {
        return runs.input(user(principal), runId, request == null ? null : request.instruction());
    }

    @PostMapping("/{runId}/cancel")
    public AgentRunDto cancel(@PathVariable String runId, Principal principal) {
        return runs.cancel(user(principal), runId);
    }

    @GetMapping(path = "/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(@PathVariable String runId,
            @RequestParam(defaultValue = "0") long afterEventId,
            @RequestHeader(value = "Last-Event-ID", required = false) Long lastEventId, Principal principal) {
        long userId = user(principal);
        runs.get(userId, runId);
        long after = lastEventId == null ? afterEventId : lastEventId;
        if (after < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Event cursor must not be negative.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no").body(events.subscribe(userId, runId, after));
    }

    private long user(Principal principal) { return users.requireUserId(principal == null ? null : principal.getName()); }
}
