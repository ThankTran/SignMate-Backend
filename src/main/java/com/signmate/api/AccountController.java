package com.signmate.api;

import com.signmate.service.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AccountController {

    private final UserService users;
    private final StatsService stats;
    private final PracticeService practice;
    private final AccountDeletionService deletion;

    public AccountController(
        UserService users,
        StatsService stats,
        PracticeService practice,
        AccountDeletionService deletion
    ) {
        this.users = users;
        this.stats = stats;
        this.practice = practice;
        this.deletion = deletion;
    }

    @DeleteMapping("/me")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@RequestBody(required = false) DeleteAccount request) {
        deletion.deleteCurrent(request == null ? null : request.password());
    }

    public record DeleteAccount(String password) {}

    @PostMapping("/auth/sync")
    public Map<String, Object> sync(
        @Valid @RequestBody(required = false) Requests.AuthSync request
    ) {
        return users.sync(request == null ? null : request.name());
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        return users.me();
    }

    @PatchMapping("/me/curriculum-level")
    public Map<String, Object> curriculumLevel(@Valid @RequestBody Requests.CurriculumLevel r) {
        return users.updateCurriculumLevel(r.level());
    }

    @PatchMapping("/me")
    public Map<String, Object> profile(@Valid @RequestBody Requests.Profile r) {
        return users.update(r);
    }

    @GetMapping("/me/stats")
    public Map<String, Object> stats() {
        return stats.stats();
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        return stats.dashboard();
    }

    @GetMapping("/leaderboard")
    public Map<String, Object> leaderboard(
        @RequestParam(defaultValue = "all") String scope,
        @RequestParam(defaultValue = "50") int limit
    ) {
        return stats.leaderboard(scope, limit);
    }

    @GetMapping("/practice/sessions")
    public List<Map<String, Object>> history() {
        return practice.history();
    }

    @PostMapping("/practice/sessions")
    public Map<String, Object> practice(@Valid @RequestBody Requests.Practice r) {
        return practice.start(r);
    }

    @PostMapping("/practice/sessions/{id}/finish")
    public Map<String, Object> finish(@PathVariable UUID id) {
        return practice.finish(id);
    }

    @PostMapping("/practice/analyze")
    public Map<String, Object> analyze() {
        throw new ApiException(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "AI_NOT_CONFIGURED",
            "Sign recognition provider is not configured"
        );
    }
}
