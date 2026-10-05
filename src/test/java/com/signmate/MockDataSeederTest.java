package com.signmate;

import static org.assertj.core.api.Assertions.*;

import com.signmate.domain.*;
import com.signmate.repository.UserRepository;
import com.signmate.seed.MockDataSeeder;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = "spring.datasource.url=jdbc:h2:mem:mock-seed-tests;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
)
@ActiveProfiles("test")
@Transactional
class MockDataSeederTest {

    @Autowired
    MockDataSeeder seed;

    @Autowired
    EntityManager em;

    @Autowired
    UserRepository users;

    @Test
    void everyApplicationTableHasAtLeastTenRowsAndRerunsAreIdempotent() {
        Map<String, Long> first = seed.seed();

        assertThat(first).hasSize(19);
        first.forEach((table, count) -> assertThat(count).as(table).isGreaterThanOrEqualTo(10L));
        assertThat(first)
            .containsEntry("app_users", 10L)
            .containsEntry("chapters", 10L)
            .containsEntry("lessons", 30L)
            .containsEntry("questions", 240L)
            .containsEntry("answers", 240L)
            .containsEntry("lesson_attempts", 30L)
            .containsEntry("call_reviews", 20L)
            .containsEntry("chat_messages", 20L);
        em.flush();
        em.clear();
        assertThat(seed.seed()).isEqualTo(first);
        for (AppUser u : users.findAll()) {
            Long amount = em
                .createQuery("select sum(e.amount) from XpEvent e where e.user=:u", Long.class)
                .setParameter("u", u)
                .getSingleResult();

            assertThat(u.xp).isEqualTo(amount.intValue()).isEqualTo(490);
        }

        assertThat(
            em
                .createQuery(
                    "select count(r) from CallReview r where r.user<>r.call.caller and r.user<>r.call.callee",
                    Long.class
                )
                .getSingleResult()
        ).isZero();
        assertThat(
            em
                .createQuery(
                    "select count(t) from MatchTicket t where t.expiresAt>CURRENT_TIMESTAMP",
                    Long.class
                )
                .getSingleResult()
        ).isZero();
    }

    @Test
    void existingUsersAndCurriculumArePreserved() {
        AppUser real = new AppUser();

        real.firebaseUid = "real-user";
        real.name = "Existing user";
        real.xp = 777;
        em.persist(real);
        Lesson lesson = em.find(Lesson.class, 1L);
        String title = lesson.title;

        seed.seed();
        em.flush();
        em.clear();
        assertThat(users.findByFirebaseUid("real-user").orElseThrow().xp).isEqualTo(777);
        assertThat(em.find(Lesson.class, 1L).title).isEqualTo(title);
        assertThat(users.count()).isEqualTo(11);
    }
}
