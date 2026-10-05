package com.signmate.api;

import com.signmate.service.SocialService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class SocialController {

    private final SocialService social;

    public SocialController(SocialService social) {
        this.social = social;
    }

    @PostMapping("/blocks")
    public Map<String, Object> block(@Valid @RequestBody Requests.FriendRequest r) {
        return social.block(r.userId());
    }

    @DeleteMapping("/blocks/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void unblock(@PathVariable UUID id) {
        social.unblock(id);
    }

    @GetMapping("/users/{id}/profile")
    public Map<String, Object> profile(@PathVariable UUID id) {
        return social.publicProfile(id);
    }

    @GetMapping("/users/{id}/friends")
    public List<Map<String, Object>> friendsOf(@PathVariable UUID id) {
        return social.publicFriends(id);
    }

    @PostMapping("/friends/requests/{id}/undo-rejection")
    public FriendDto undoRejection(@PathVariable UUID id) {
        return social.undoRejection(id);
    }

    @GetMapping("/users/search")
    public List<FriendDto> search(@RequestParam String q) {
        return social.search(q);
    }

    @GetMapping("/friends")
    public List<FriendDto> friends() {
        return social.friends("accepted");
    }

    @GetMapping("/friends/requests")
    public List<FriendDto> requests(@RequestParam(defaultValue = "incoming") String direction) {
        return social.friends("pending", direction);
    }

    @PostMapping("/friends/requests")
    public FriendDto request(@Valid @RequestBody Requests.FriendRequest r) {
        return social.request(r);
    }

    @PatchMapping("/friends/requests/{id}")
    public Object decide(@PathVariable UUID id, @Valid @RequestBody Requests.Decision r) {
        return social.decide(id, r);
    }

    @PostMapping("/me/presence")
    public Map<String, Object> ping() {
        return social.ping();
    }

    @DeleteMapping("/friends/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id) {
        social.removeFriend(id);
    }

    @GetMapping("/notifications")
    public List<Map<String, Object>> notifications() {
        return social.notifications();
    }

    @GetMapping("/notifications/unread-count")
    public Map<String, Object> unreadCount() {
        return social.unreadCount();
    }

    @PatchMapping("/notifications/read-all")
    public Map<String, Object> readAll() {
        return social.readAllNotifications();
    }

    @PatchMapping("/notifications/{id}/read")
    public Map<String, Object> read(@PathVariable UUID id) {
        return social.readNotification(id);
    }
}
