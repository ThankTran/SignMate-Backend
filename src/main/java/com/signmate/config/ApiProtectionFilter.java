package com.signmate.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.api.ErrorBody;
import io.github.bucket4j.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

public class ApiProtectionFilter extends OncePerRequestFilter {

    private record Entry(Bucket bucket, long expiresAt) {}

    private final Map<String, Entry> buckets = new ConcurrentHashMap<>();
    private final ObjectMapper json;
    private final boolean limited;

    public ApiProtectionFilter(ObjectMapper json, boolean limited) {
        this.json = json;
        this.limited = limited;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain chain
    ) throws ServletException, IOException {
        if (
            limited &&
            "POST".equals(request.getMethod()) &&
            request.getRequestURI().startsWith("/api/auth/")
        ) {
            long now = System.currentTimeMillis();

            buckets.entrySet().removeIf((e) -> e.getValue().expiresAt < now);
            String key = "auth:" + request.getRemoteAddr();
            Entry entry = buckets.computeIfAbsent(key, (k) ->
                new Entry(
                    Bucket.builder()
                        .addLimit((limit) ->
                            limit.capacity(20).refillIntervally(20, Duration.ofMinutes(1))
                        )
                        .build(),
                    now + 60000
                )
            );

            if (!entry.bucket.tryConsume(1)) {
                reject(response, 429, "RATE_LIMITED", "Too many authentication attempts", 60);

                return;
            }
        }

        var authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            String path = request.getRequestURI(),
                category = null;
            long capacity = 0,
                seconds = 0;

            if (limited && "POST".equals(request.getMethod())) {
                if (path.matches("/api/calls/[^/]+/messages")) {
                    category = "chat";
                    capacity = 20;
                    seconds = 60;
                } else if (path.matches("/api/calls/[^/]+/reports")) {
                    category = "report";
                    capacity = 5;
                    seconds = 3600;
                } else if (path.equals("/api/friends/requests")) {
                    category = "friend-request";
                    capacity = 30;
                    seconds = 86400;
                } else if (path.equals("/api/matching")) {
                    category = "matching";
                    capacity = 30;
                    seconds = 60;
                } else if (path.equals("/api/lessons/check-answer")) {
                    category = "check-answer";
                    capacity = 60;
                    seconds = 60;
                }
            }

            if (category != null) {
                long now = System.currentTimeMillis(),
                    tokens = capacity,
                    period = seconds;

                if (buckets.size() > 1000) {
                    buckets.entrySet().removeIf((entry) -> entry.getValue().expiresAt < now);
                }

                String key = jwt.getSubject() + ":" + category;
                Entry entry = buckets.compute(key, (k, old) ->
                    old != null && old.expiresAt > now
                        ? old
                        : new Entry(
                              Bucket.builder()
                                  .addLimit((limit) ->
                                      limit
                                          .capacity(tokens)
                                          .refillIntervally(tokens, Duration.ofSeconds(period))
                                  )
                                  .build(),
                              now + period * 1000
                          )
                );
                ConsumptionProbe probe = entry.bucket.tryConsumeAndReturnRemaining(1);

                if (!probe.isConsumed()) {
                    long wait = Math.max(
                        1,
                        (long) Math.ceil(probe.getNanosToWaitForRefill() / 1_000_000_000.0)
                    );

                    reject(
                        response,
                        429,
                        "RATE_LIMITED",
                        "Too many requests; try again later",
                        wait
                    );

                    return;
                }
            }
        }

        chain.doFilter(request, response);
    }

    private void reject(
        HttpServletResponse response,
        int status,
        String code,
        String message,
        long wait
    ) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        Map<String, Object> body = ErrorBody.of(status, code, message);

        if (wait > 0) {
            response.setHeader("Retry-After", Long.toString(wait));
            body.put("retryAfter", wait);
        }

        json.writeValue(response.getOutputStream(), body);
    }
}
