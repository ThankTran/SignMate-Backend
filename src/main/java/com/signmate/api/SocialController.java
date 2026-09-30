package com.signmate.api;
import com.signmate.service.SocialService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api")
public class SocialController {
    private final SocialService social;
    public SocialController(SocialService social) {this.social=social;}
    @GetMapping("/users/search") public List<Map<String,Object>> search(@RequestParam String q) {return social.search(q);}
    @GetMapping("/friends") public List<Map<String,Object>> friends() {return social.friends("accepted");}
    @GetMapping("/friends/requests") public List<Map<String,Object>> requests() {return social.friends("pending");}
    @PostMapping("/friends/requests") public Map<String,Object> request(@Valid @RequestBody Requests.FriendRequest r) {return social.request(r);}
    @PatchMapping("/friends/requests/{id}") public Map<String,Object> decide(@PathVariable UUID id,@Valid @RequestBody Requests.Decision r) {return social.decide(id,r);}
    @DeleteMapping("/friends/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id) {social.removeFriend(id);}
    @GetMapping("/notifications") public List<Map<String,Object>> notifications() {return social.notifications();}
    @PatchMapping("/notifications/{id}/read") public Map<String,Object> read(@PathVariable UUID id) {return social.readNotification(id);}
}

