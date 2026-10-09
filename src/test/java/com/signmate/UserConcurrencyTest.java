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

    @Autowired
    jakarta.persistence.EntityManagerFactory emf;

    @Test
    void presenceCommittedAfterProfileReadDoesNotCauseOptimisticConflict() {
        var first = emf.createEntityManager();
        var second = emf.createEntityManager();
        java.util.UUID id = null;
        try {
            first.getTransaction().begin();
            var user = new com.signmate.domain.AppUser();
            user.firebaseUid = "presence-race-" + UUID.randomUUID();
            user.name = "Before";
            first.persist(user);
            first.getTransaction().commit();
            id = user.id;
            first.clear();
            first.getTransaction().begin();
            user = first.find(com.signmate.domain.AppUser.class, id);
            long version = user.version;
            second.getTransaction().begin();
            second
                .createQuery("update AppUser u set u.lastSeenAt=:now where u.id=:id")
                .setParameter("now", java.time.Instant.now())
                .setParameter("id", id)
                .executeUpdate();
            second.getTransaction().commit();
            user.name = "After";
            user.curriculumLevel = "Nâng cao";
            user.onboardingComplete = true;
            first.getTransaction().commit();
            first.clear();
            var saved = first.find(com.signmate.domain.AppUser.class, id);
            assertThat(saved.version).isEqualTo(version + 1);
            assertThat(saved.lastSeenAt).isNotNull();
            assertThat(saved.name).isEqualTo("After");
            assertThat(saved.onboardingComplete).isTrue();
        } finally {
            if (first.getTransaction().isActive()) first.getTransaction().rollback();
            if (second.getTransaction().isActive()) second.getTransaction().rollback();
            first.close();
            second.close();
            if (id != null) users.deleteById(id);
        }
    }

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
