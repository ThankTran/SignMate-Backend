package com.signmate;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.config.*;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class ApiProtectionTest {

    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    private void login(String uid) {
        Jwt token = Jwt.withTokenValue("test").header("alg", "none").subject(uid).build();

        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    private MockHttpServletResponse send(ApiProtectionFilter filter, String path) throws Exception {
        var request = new MockHttpServletRequest("POST", path);
        var response = new MockHttpServletResponse();

        new RequestIdFilter().doFilter(request, response, (req, res) ->
            filter.doFilter(req, res, (r, s) -> s.getWriter().write("OK"))
        );

        return response;
    }

    @Test
    void rawForwardedHeadersCannotBypassRemoteAddressRateLimit() throws Exception {
        var filter = new ApiProtectionFilter(json, true);
        for (int i = 0; i < 21; i++) {
            var request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("203.0.113.10");
            request.addHeader("X-Forwarded-For", "198.51.100." + i);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (r, s) -> {});
            assertThat(response.getStatus()).isEqualTo(i < 20 ? 200 : 429);
        }
        var request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr("203.0.113.11");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (r, s) -> {});
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void anonymousAuthenticationIsRateLimited() throws Exception {
        var filter = new ApiProtectionFilter(json, true);

        for (int i = 0; i < 20; i++) {
            assertThat(send(filter, "/api/auth/login").getStatus()).isEqualTo(200);
        }

        var blocked = send(filter, "/api/auth/register");

        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("60");
    }

    @Test
    void eachRateLimitIsPerUserAndReturnsRetryAfter() throws Exception {
        var limits = Map.of(
            "/api/calls/test/messages",
            20,
            "/api/calls/test/reports",
            5,
            "/api/friends/requests",
            30,
            "/api/matching",
            30,
            "/api/lessons/check-answer",
            60
        );

        for (var limit : limits.entrySet()) {
            var filter = new ApiProtectionFilter(json, true);

            login("alice");
            for (int n = 0; n < limit.getValue(); n++) {
                assertThat(send(filter, limit.getKey()).getStatus()).isEqualTo(200);
            }

            var blocked = send(filter, limit.getKey());

            assertThat(blocked.getStatus()).isEqualTo(429);
            assertThat(Long.parseLong(blocked.getHeader("Retry-After"))).isPositive();
            assertThat(json.readTree(blocked.getContentAsString()).get("code").asText()).isEqualTo(
                "RATE_LIMITED"
            );
            login("bob");
            assertThat(send(filter, limit.getKey()).getStatus()).isEqualTo(200);
        }
    }

    @Test
    void bodyLimitAlsoRejectsUnknownContentLengthAndPreservesSmallBodies() throws Exception {
        var filter = new RequestBodyLimitFilter(json, 10);
        var request = new MockHttpServletRequest("POST", "/api/test") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };

        request.setContent(new byte[11]);
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response, (r, s) -> {
            throw new AssertionError("Oversized body reached application");
        });
        assertThat(response.getStatus()).isEqualTo(413);
        var small = new MockHttpServletRequest("POST", "/api/test");

        small.setContent("hello".getBytes());
        filter.doFilter(small, new MockHttpServletResponse(), (r, s) ->
            assertThat(r.getInputStream().readAllBytes()).isEqualTo("hello".getBytes())
        );
    }
}
