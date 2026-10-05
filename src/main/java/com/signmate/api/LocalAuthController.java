package com.signmate.api;

import com.signmate.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class LocalAuthController {

    public record Registration(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(min = 8, max = 72) String password
    ) {}

    public record Login(
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(max = 72) String password
    ) {}

    public record Password(
        @NotBlank @Size(max = 72) String currentPassword,
        @NotBlank @Size(min = 8, max = 72) String newPassword
    ) {}

    private final LocalAuthService auth;
    private final UserService users;

    public LocalAuthController(LocalAuthService auth, UserService users) {
        this.auth = auth;
        this.users = users;
    }

    @PostMapping("/register")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public void register(@Valid @RequestBody Registration r) {
        auth.register(r.name(), r.email(), r.password());
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody Login r) {
        return auth.login(r.email(), r.password());
    }

    @PostMapping("/logout")
    public void logout(@AuthenticationPrincipal Jwt jwt) {
        auth.logout(jwt.getTokenValue());
    }

    @PostMapping("/password")
    public Map<String, Object> password(
        @AuthenticationPrincipal Jwt jwt,
        @Valid @RequestBody Password r
    ) {
        return auth.changePassword(jwt.getSubject(), r.currentPassword(), r.newPassword());
    }

    @PostMapping("/onboarding")
    public Map<String, Object> onboarding() {
        return users.completeOnboarding();
    }
}
