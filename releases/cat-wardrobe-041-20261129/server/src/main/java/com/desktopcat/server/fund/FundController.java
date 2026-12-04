package com.desktopcat.server.fund;

import com.desktopcat.server.fund.FundModels.*;
import com.desktopcat.server.identity.application.CurrentUserService;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/funds")
public class FundController {
    private final FundService service;
    private final CurrentUserService users;
    public FundController(FundService service,CurrentUserService users) { this.service=service; this.users=users; }
    private long user(Principal principal) { return users.requireUserId(principal==null?null:principal.getName()); }
    @GetMapping public List<WatchRow> list(Principal p) { return service.list(user(p)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public List<WatchRow> add(@RequestBody AddWatch request,Principal p) { return service.add(user(p),request); }
    @GetMapping("/{code}") public Map<String,Object> detail(@PathVariable String code,@RequestParam(required=false) LocalDate date,Principal p) {
        return service.context(user(p),code,date);
    }
    @PatchMapping("/{code}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toggle(@PathVariable String code,@RequestBody ToggleWatch request,Principal p) { service.toggle(user(p),code,request.enabled()); }
    @DeleteMapping("/{code}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String code,Principal p) { service.remove(user(p),code); }
}
