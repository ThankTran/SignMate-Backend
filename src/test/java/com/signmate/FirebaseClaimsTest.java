package com.signmate;

import com.signmate.config.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.assertj.core.api.Assertions.*;
import org.springframework.test.util.ReflectionTestUtils;

class FirebaseClaimsTest {
    @SuppressWarnings("unchecked")
    private final OAuth2TokenValidator<Jwt> validator=(OAuth2TokenValidator<Jwt>)
        ReflectionTestUtils.invokeMethod(new SecurityConfig(),"firebaseValidator","project-test");
    private Jwt.Builder valid() {
        return Jwt.withTokenValue("test").header("alg","RS256").subject("firebase-user")
            .issuer("https://securetoken.google.com/project-test").audience(List.of("project-test"))
            .issuedAt(Instant.now().minusSeconds(30)).expiresAt(Instant.now().plusSeconds(3600));
    }
    @Test void validClaimsPass() {assertThat(validator.validate(valid().build()).hasErrors()).isFalse();}
    @Test void wrongAudienceFails() {assertThat(validator.validate(valid().audience(List.of("other")).build()).hasErrors()).isTrue();}
    @Test void wrongIssuerFails() {assertThat(validator.validate(valid().issuer("https://attacker.example").build()).hasErrors()).isTrue();}
    @Test void expiredTokenFails() {
        assertThat(validator.validate(valid().issuedAt(Instant.now().minusSeconds(7200))
            .expiresAt(Instant.now().minusSeconds(3600)).build()).hasErrors()).isTrue();
    }
    @Test void futureIssuedTokenFails() {assertThat(validator.validate(valid().issuedAt(Instant.now().plusSeconds(180)).build()).hasErrors()).isTrue();}
    @Test void emptySubjectFails() {assertThat(validator.validate(valid().subject("").build()).hasErrors()).isTrue();}
    @Test void missingAudienceFails() {assertThat(validator.validate(valid().claims(c -> c.remove("aud")).build()).hasErrors()).isTrue();}
    @Test void missingExpirationFails() {assertThat(validator.validate(valid().claims(c -> c.remove("exp")).build()).hasErrors()).isTrue();}
}
