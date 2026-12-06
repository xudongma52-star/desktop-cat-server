package com.desktopcat.server.wiki;

import com.desktopcat.server.identity.application.CurrentUserService;
import com.desktopcat.server.wiki.WikiModels.*;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;

@RestController
@Profile("postgres")
@RequestMapping("/api/wiki")
public class WikiController {
    private final WikiService wiki;
    private final WikiTokenService tokens;
    private final CurrentUserService users;
    private final WikiSearchService search;

    public WikiController(WikiService wiki, WikiTokenService tokens, CurrentUserService users, WikiSearchService search) {
        this.wiki = wiki; this.tokens = tokens; this.users = users; this.search = search;
    }
    private long user(Principal principal) { return users.requireUserId(principal == null ? null : principal.getName()); }

    @GetMapping("/pages")
    public List<PageRow> pages(@RequestParam(required=false) String project,
            @RequestParam(required=false) String q, Principal principal) {
        if (CurrentUserService.isReadOnlySession()) return wiki.listPublic(user(principal), project, q);
        return wiki.list(user(principal), project);
    }
    @GetMapping("/pages/{id}")
    public PageDetail page(@PathVariable long id, Principal principal) {
        long userId = user(principal);
        return CurrentUserService.isReadOnlySession() ? wiki.getPublic(userId, id) : wiki.get(userId, id);
    }

    @PostMapping("/pages")
    @ResponseStatus(HttpStatus.CREATED)
    public PageDetail create(@RequestBody SavePage request, Principal principal) { return wiki.create(user(principal), request); }

    @PutMapping("/pages/{id}")
    public PageDetail update(@PathVariable long id, @RequestBody SavePage request, Principal principal) {
        return wiki.update(user(principal), id, request);
    }
    @DeleteMapping("/pages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, @RequestParam int version, Principal principal) { wiki.delete(user(principal), id, version); }

    @GetMapping("/sources")
    public List<SourceOption> sources(@RequestParam(required=false) String q, Principal principal) { return wiki.sourceOptions(user(principal), q); }

    @GetMapping("/context")
    public Map<String,Object> context(@RequestParam String project, Principal principal) { return wiki.context(user(principal), project); }

    @PostMapping("/search")
    public Object search(@RequestBody SearchRequest request, Principal principal) {
        return search.search(new Access(user(principal), request.project(), "site", true, false), request.query(),request.recordType(),Boolean.TRUE.equals(request.compiledOnly()));
    }

    @GetMapping("/tokens")
    public List<TokenRow> tokens(Principal principal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return tokens.list(user(principal));
    }
    @PostMapping("/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedToken createToken(@RequestBody CreateToken request, Principal principal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return tokens.create(user(principal), request);
    }
    @DeleteMapping("/tokens/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable String id, Principal principal) { tokens.revoke(user(principal), id); }
}
