package com.signmate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.repository.UserRepository;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LocalAuthTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    String email = "account-" + UUID.randomUUID() + "@example.com";
    String password = "TestPassword123!";

    String body(Object value) throws Exception {
        return json.writeValueAsString(value);
    }

    String login(String password) throws Exception {
        var result = mvc
            .perform(
                post("/api/auth/login")
                    .contentType("application/json")
                    .content(body(Map.of("email", email, "password", password)))
            )
            .andExpect(status().isOk())
            .andReturn();

        return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    void register() throws Exception {
        mvc.perform(
            post("/api/auth/register")
                .contentType("application/json")
                .content(
                    body(
                        Map.of(
                            "name",
                            "Người dùng thật",
                            "email",
                            email.toUpperCase(Locale.ROOT),
                            "password",
                            password
                        )
                    )
                )
        ).andExpect(status().isCreated());
    }

    @Test
    void registrationLoginPasswordAndDeleteLifecycle() throws Exception {
        register();

        try {
            var stored = users.findByLoginEmail(email).orElseThrow();

            assertThat(stored.passwordHash).startsWith("$2a$").isNotEqualTo(password);
            mvc.perform(
                post("/api/auth/register")
                    .contentType("application/json")
                    .content(
                        body(Map.of("name", "Duplicate", "email", email, "password", password))
                    )
            ).andExpect(status().isConflict());
            mvc.perform(
                post("/api/auth/login")
                    .contentType("application/json")
                    .content(body(Map.of("email", email, "password", "incorrect")))
            )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
            mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
            String token = login(password),
                second = login(password);

            mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
            assertThat(
                jdbc.queryForObject(
                    "select count(*) from account_sessions where token_hash=?",
                    Integer.class,
                    token
                )
            ).isZero();
            mvc.perform(post("/api/auth/onboarding").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingComplete").value(true));
            mvc.perform(
                post("/api/auth/password")
                    .header("Authorization", "Bearer " + token)
                    .contentType("application/json")
                    .content(
                        body(Map.of("currentPassword", "wrong", "newPassword", "NewPassword123!"))
                    )
            ).andExpect(status().isUnauthorized());
            mvc.perform(
                post("/api/auth/password")
                    .header("Authorization", "Bearer " + token)
                    .contentType("application/json")
                    .content(
                        body(Map.of("currentPassword", password, "newPassword", "NewPassword123!"))
                    )
            ).andExpect(status().isOk());
            mvc.perform(get("/api/me").header("Authorization", "Bearer " + second)).andExpect(
                status().isUnauthorized()
            );
            String fresh = login("NewPassword123!");

            mvc.perform(
                delete("/api/me")
                    .header("Authorization", "Bearer " + fresh)
                    .contentType("application/json")
                    .content(body(Map.of("password", "wrong")))
            ).andExpect(status().isUnauthorized());
            mvc.perform(
                delete("/api/me")
                    .header("Authorization", "Bearer " + fresh)
                    .contentType("application/json")
                    .content(body(Map.of("password", "NewPassword123!")))
            ).andExpect(status().isNoContent());
            mvc.perform(get("/api/me").header("Authorization", "Bearer " + fresh)).andExpect(
                status().isUnauthorized()
            );
            assertThat(users.findByLoginEmail(email)).isEmpty();
        } finally {
            users.findByLoginEmail(email).ifPresent(users::delete);
        }
    }

    @Test
    void logoutExpiryAndInvalidTokens() throws Exception {
        register();

        try {
            String token = login(password);

            mvc.perform(
                post("/api/auth/logout").header("Authorization", "Bearer " + token)
            ).andExpect(status().isOk());
            mvc.perform(get("/api/me").header("Authorization", "Bearer " + token)).andExpect(
                status().isUnauthorized()
            );
            String expired = login(password);

            jdbc.update(
                "update account_sessions set expires_at=? where user_id=?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)),
                users.findByLoginEmail(email).orElseThrow().id
            );
            mvc.perform(get("/api/me").header("Authorization", "Bearer " + expired)).andExpect(
                status().isUnauthorized()
            );
            mvc.perform(
                get("/api/me").header("Authorization", "Bearer fake.firebase.token")
            ).andExpect(status().isUnauthorized());
        } finally {
            users.findByLoginEmail(email).ifPresent(users::delete);
        }
    }
}
