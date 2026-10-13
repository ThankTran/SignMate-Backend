package com.signmate.api;

import com.signmate.service.AppointmentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {
    private final AppointmentService service;
    public AppointmentController(AppointmentService service) { this.service = service; }
    public record Create(@NotNull UUID partnerId, @NotNull @Future Instant startsAt,
                         @NotBlank @Size(max = 150) String topic) {}
    public record Decision(@NotBlank @Pattern(regexp = "accept|decline") String action) {}
    @GetMapping
    public List<Map<String, Object>> list() { return service.list(); }
    @PostMapping
    public Map<String, Object> create(@Valid @RequestBody Create request) { return service.create(request); }
    @PatchMapping("/{id}")
    public Map<String, Object> decide(@PathVariable UUID id, @Valid @RequestBody Decision request) {
        return service.decide(id, request.action());
    }
}
