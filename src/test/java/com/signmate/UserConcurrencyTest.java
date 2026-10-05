package com.signmate;

import static org.assertj.core.api.Assertions.*;

import com.signmate.repository.UserRepository;
import com.signmate.service.UserService;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class UserConcurrencyTest {

    @Autowired
    UserService service;

    @Autowired
    UserRepository users;

    @Test
    void concurrentFirstAccessCreatesOneUser() throws Exception {
        String uid = "concurrent-" + UUID.randomUUID();
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<UUID> request = () -> {
            var context = SecurityContextHolder.createEmptyContext();

            context.setAuthentication(
                new JwtAuthenticationToken(
                    Jwt.withTokenValue("test")
                        .header("alg", "none")
                        .subject(uid)
                        .claim("name", "😀 Người học")
                        .build()
                )
            );
            SecurityContextHolder.setContext(context);

            try {
                start.await(5, TimeUnit.SECONDS);

                return service.current().id;
            } finally {
                SecurityContextHolder.clearContext();
            }
        };

        try {
            Future<UUID> first = pool.submit(request),
                second = pool.submit(request);

            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
            assertThat(
                users
                    .findAll()
                    .stream()
                    .filter((u) -> uid.equals(u.firebaseUid))
                    .count()
            ).isEqualTo(1);
        } finally {
            pool.shutdownNow();
            users.findByFirebaseUid(uid).ifPresent(users::delete);
        }
    }

    @Test
    void namesAreTrimmedByCodePoint() {
        String value = UserService.cleanName("😀".repeat(101));

        assertThat(value.codePointCount(0, value.length())).isEqualTo(100);
        assertThat(UserService.cleanName("\u0000  Hồng  ")).isEqualTo("Hồng");
    }
}
