package com.signmate.config;

import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.*;

@Configuration
public class SecurityConfig {
    @Bean
    JwtDecoder jwtDecoder(OAuth2TokenValidator<Jwt> firebaseValidator) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(
            "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com").build();
        decoder.setJwtValidator(firebaseValidator);
        return decoder;
    }

    @Bean
    OAuth2TokenValidator<Jwt> firebaseValidator(@Value("${app.firebase-project-id}") String project) {
        OAuth2TokenValidator<Jwt> claims = token -> {
            String subject = token.getSubject();
            boolean valid = token.getAudience() != null && token.getAudience().contains(project) && subject != null
                && !subject.isBlank() && subject.length() <= 128 && token.getExpiresAt() != null
                && token.getIssuedAt() != null && !token.getIssuedAt().isAfter(java.time.Instant.now().plusSeconds(60));
            return valid ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Invalid Firebase audience or subject", null));
        };
        return new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer("https://securetoken.google.com/" + project), claims);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http,com.fasterxml.jackson.databind.ObjectMapper json,@Value("${app.require-email-verified:false}") boolean verified,@Value("${app.rate-limit.enabled:true}") boolean limited) throws Exception {
        org.springframework.security.web.access.AccessDeniedHandler denied=(request,response,error)->{response.setStatus(403);response.setContentType("application/json");json.writeValue(response.getOutputStream(),com.signmate.api.ErrorBody.of(403,"FORBIDDEN","Access denied"));};
        return http.csrf(c -> c.disable()).cors(c -> {})
            .addFilterAfter(new ApiProtectionFilter(json,verified,limited),org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class)
            .exceptionHandling(e->e.accessDeniedHandler(denied))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> {}).authenticationEntryPoint((request, response, error) -> {
                response.setStatus(401);
                response.setContentType("application/json");
                json.writeValue(response.getOutputStream(),com.signmate.api.ErrorBody.of(401,"UNAUTHORIZED","Firebase ID token required"));
            }).accessDeniedHandler(denied)).build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors-origins}") String origins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(origins.split(",")).map(String::trim).toList());
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setExposedHeaders(List.of("X-Request-Id","Retry-After"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
