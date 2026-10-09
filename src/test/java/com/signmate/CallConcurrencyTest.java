package com.signmate;

import static org.assertj.core.api.Assertions.*;

import com.signmate.api.Requests;
import com.signmate.domain.*;
import com.signmate.service.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = "spring.datasource.url=${CALL_TEST_DATABASE_URL:jdbc:h2:mem:call-concurrency;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}"
)
@ActiveProfiles("test")
class CallConcurrencyTest {

    @Autowired
    CallService calls;

    @Autowired
    UserService users;

    @Autowired
    EntityManager em;

    @Autowired
    PlatformTransactionManager transactions;

    private <T> T as(String uid, Callable<T> action) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("test").header("alg", "none").subject(uid).build()
            )
        );

        try {
            return action.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void simultaneousMatchersCreateExactlyOneActiveCallAndPollSameResult() throws Exception {
        String a = "match-a-" + UUID.randomUUID(),
            b = "match-b-" + UUID.randomUUID();

        as(a, users::current);
        as(b, users::current);
        var request = new Requests.Match(List.of("Du lịch", "Gia đình"));
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);

        try {
            var first = pool.submit(() ->
                as(a, () -> {
                    start.await(10, TimeUnit.SECONDS);

                    return calls.match(request);
                })
            );
            var second = pool.submit(() ->
                as(b, () -> {
                    start.await(10, TimeUnit.SECONDS);

                    return calls.match(request);
                })
            );

            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
            // Both may skip each other's locked rows; the next poll pairs them.
            Map<String, Object> alice = as(a, () -> calls.match(request)),
                bob = as(b, () -> calls.match(request));

            assertThat(alice.get("status")).isEqualTo("matched");
            assertThat(bob.get("status")).isEqualTo("matched");
            var callA = (Map<?, ?>) alice.get("call");
            var callB = (Map<?, ?>) bob.get("call");

            assertThat(callA.get("id")).isEqualTo(callB.get("id"));
            assertThat(callA.get("status")).isEqualTo("active");
            assertThat(callA.get("commonTopics")).isEqualTo(List.of("Du lịch", "Gia đình"));
            Long count = em
                .createQuery(
                    "select count(c) from CallSession c where c.caller.firebaseUid in (:a,:b) or c.callee.firebaseUid in (:a,:b)",
                    Long.class
                )
                .setParameter("a", a)
                .setParameter("b", b)
                .getSingleResult();

            assertThat(count).isEqualTo(1L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cleanupEndsExpiredCallsAndDeletesTicketsWhilePingKeepsFreshCallsAlive() throws Exception {
        String a = "ping-a-" + UUID.randomUUID(),
            b = "ping-b-" + UUID.randomUUID();
        var request = new Requests.Match(List.of("Công nghệ"));

        as(a, () -> calls.match(request));
        var matched = as(b, () -> calls.match(request));
        UUID id = (UUID) ((Map<?, ?>) matched.get("call")).get("id");

        as(a, () -> calls.ping(id));
        calls.cleanup();
        assertThat(as(a, () -> calls.get(id)).get("status")).isEqualTo("active");
        new TransactionTemplate(transactions).executeWithoutResult((status) -> {
            em.find(CallSession.class, id).callerPingAt = Instant.now().minusSeconds(61);
            em.createQuery("update MatchTicket t set t.expiresAt=:past where t.call.id=:id")
                .setParameter("past", Instant.now().minusSeconds(1))
                .setParameter("id", id)
                .executeUpdate();
        });
        calls.cleanup();
        assertThat(as(a, () -> calls.get(id)).get("status")).isEqualTo("ended");
        assertThat(
            em
                .createQuery("select count(t) from MatchTicket t where t.call.id=:id", Long.class)
                .setParameter("id", id)
                .getSingleResult()
        ).isZero();
    }
}
