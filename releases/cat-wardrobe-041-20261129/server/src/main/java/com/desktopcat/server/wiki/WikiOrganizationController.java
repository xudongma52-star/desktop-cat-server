package com.desktopcat.server.wiki;

import com.desktopcat.server.identity.application.CurrentUserService;
import com.desktopcat.server.wiki.WikiOrganizationModels.*;
import java.security.Principal;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/wiki/organization")
public class WikiOrganizationController {
    private final WikiOrganizationService service;
    private final CurrentUserService users;
    public WikiOrganizationController(WikiOrganizationService service,CurrentUserService users) { this.service=service; this.users=users; }
    private long user(Principal principal) { return users.requireUserId(principal==null?null:principal.getName()); }
    @GetMapping("/sources") public List<SourceOption> sources(@RequestParam(required=false) String recordType,Principal principal) {
        return service.options(user(principal),recordType);
    }
    @GetMapping("/tasks") public List<TaskDetail> tasks(Principal principal) { return service.recent(user(principal)); }
    @PostMapping("/tasks") @ResponseStatus(HttpStatus.CREATED)
    public TaskDetail create(@RequestBody Request request,Principal principal) { return service.create(user(principal),request); }
    @GetMapping("/tasks/{id}") public TaskDetail task(@PathVariable String id,Principal principal) { return service.detail(user(principal),id); }
    @PostMapping("/tasks/{id}/cancel") public TaskDetail cancel(@PathVariable String id,Principal principal) { return service.cancel(user(principal),id); }
}
