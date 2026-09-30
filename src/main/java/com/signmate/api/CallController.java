package com.signmate.api;
import com.signmate.service.CallService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api")
public class CallController {
    private final CallService calls;
    public CallController(CallService calls) {this.calls=calls;}
    @GetMapping("/calls/topics") public List<String> topics() {return CallService.TOPICS;}
    @GetMapping("/calls") public List<Map<String,Object>> history(@RequestParam(defaultValue="false") boolean invitations) {return calls.history(invitations);}
    @PostMapping("/calls") public Map<String,Object> invite(@Valid @RequestBody Requests.CallInvite r) {return calls.invite(r);}
    @GetMapping("/calls/{id}") public Map<String,Object> get(@PathVariable UUID id) {return calls.get(id);}
    @PatchMapping("/calls/{id}") public Map<String,Object> decide(@PathVariable UUID id,@Valid @RequestBody Requests.Decision r) {return calls.decide(id,r);}
    @PostMapping("/calls/{id}/end") public Map<String,Object> end(@PathVariable UUID id) {return calls.end(id);}
    @PostMapping("/calls/{id}/reviews") public Map<String,Object> review(@PathVariable UUID id,@Valid @RequestBody Requests.Review r) {return calls.review(id,r);}
    @PostMapping("/calls/{id}/reports") public Map<String,Object> report(@PathVariable UUID id,@Valid @RequestBody Requests.Report r) {return calls.report(id,r);}
    @PostMapping("/calls/{id}/signals") public Map<String,Object> signal(@PathVariable UUID id,@Valid @RequestBody Requests.Signal r) {return calls.signal(id,r);}
    @GetMapping("/calls/{id}/signals") public List<Map<String,Object>> signals(@PathVariable UUID id,@RequestParam(defaultValue="0") long after) {return calls.signals(id,after);}
    @PostMapping("/calls/{id}/messages") public Map<String,Object> chat(@PathVariable UUID id,@Valid @RequestBody Requests.Chat r) {return calls.chat(id,r);}
    @GetMapping("/calls/{id}/messages") public List<Map<String,Object>> messages(@PathVariable UUID id,@RequestParam(defaultValue="0") long after) {return calls.messages(id,after);}
    @PostMapping("/matching") public Map<String,Object> match(@Valid @RequestBody Requests.Match r) {return calls.match(r);}
    @DeleteMapping("/matching") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void cancel() {calls.cancelMatch();}
}

