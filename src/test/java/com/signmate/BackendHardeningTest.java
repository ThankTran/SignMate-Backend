package com.signmate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.signmate.api.Requests;
import com.signmate.domain.*;
import com.signmate.service.*;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BackendHardeningTest {

    @Autowired
    EntityManager em;

    @Autowired
    UserService users;

    @Autowired
    SocialService social;

    @Autowired
    CallService calls;

    @Autowired
    LearningService learning;

    @Autowired
    PracticeService practice;

    @Autowired
    HeartsPolicy hearts;

    @Autowired
    MockMvc mvc;

    AppUser me, other;

    @BeforeEach
    void setup() {
        me = user("hardening-" + UUID.randomUUID());
        other = user("other-" + UUID.randomUUID());
        SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("test").header("alg", "none").subject(me.firebaseUid).build()
            )
        );
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    AppUser user(String uid) {
        AppUser u = new AppUser();
        u.firebaseUid = uid;
        u.name = "Test";
        em.persist(u);
        return u;
    }

    CallSession active() {
        CallSession c = new CallSession();
        c.caller = me;
        c.callee = other;
        c.topic = "Gia đình";
        c.status = "active";
        c.startedAt = Instant.now().minusSeconds(90);
        c.lastPingAt = Instant.now();
        c.callerPingAt = Instant.now();
        c.calleePingAt = Instant.now();
        em.persist(c);
        em.flush();
        return c;
    }

    @Test
    void practiceRequiresTrustedVerificationAndAwardsOnce() {
        var first = practice.start(new Requests.Practice("unverified", "A"));
        assertThat(practice.finish((UUID) first.get("id")).get("xp")).isEqualTo(0);
        var second = practice.start(new Requests.Practice("verified", "A"));
        UUID id = (UUID) second.get("id");
        em.find(PracticeSession.class, id).verified = true;
        assertThat(practice.finish(id).get("xp")).isEqualTo(10);
        practice.finish(id);
        assertThat(me.xp).isEqualTo(10);
    }

    @Test
    void nextHeartAccountsForUnrefreshedIntervalsAndFullBalance() {
        Instant now = Instant.now();
        me.hearts = 1;
        me.heartsUpdatedAt = now.minusSeconds(65 * 60);
        assertThat(hearts.next(me, now)).isEqualTo(me.heartsUpdatedAt.plusSeconds(90 * 60));
        me.hearts = 4;
        assertThat(hearts.next(me, now)).isNull();
    }

    @Test
    void presenceDoesNotIncrementVersionOrOverwriteProfile() {
        em.flush();
        long version = me.version;
        social.ping();
        em.refresh(me);
        assertThat(me.version).isEqualTo(version);
        assertThat(me.lastSeenAt).isNotNull();
        me.bio = "Updated";
        em.flush();
        assertThat(me.version).isEqualTo(version + 1);
    }

    @Test
    void eitherParticipantCanExpireCallAndReadDoesNotMutate() {
        CallSession c = active();
        c.calleePingAt = Instant.now().minusSeconds(61);
        em.flush();
        assertThat(calls.get(c.id).get("status")).isEqualTo("active");
        calls.cleanup();
        assertThat(c.status).isEqualTo("ended");
    }

    @Test
    void pingUpdatesOnlyOwnClockAndReportIdentifiesOtherUser() {
        CallSession c = active();
        Instant before = c.calleePingAt;
        calls.ping(c.id);
        assertThat(c.calleePingAt).isEqualTo(before);
        var report = calls.report(c.id, new Requests.Report("Test report"));
        assertThat(em.find(CallReport.class, report.get("id")).reportedUser.id).isEqualTo(other.id);
    }

    @Test
    void blockEndsCallAndUnblockRequiresNewFriendRequest() {
        CallSession c = active();
        Friendship f = new Friendship();
        f.sender = me;
        f.recipient = other;
        f.pairKey =
            me.id.toString().compareTo(other.id.toString()) < 0
                ? me.id + ":" + other.id
                : other.id + ":" + me.id;
        f.status = "accepted";
        em.persist(f);
        em.flush();
        social.block(other.id);
        assertThat(c.status).isEqualTo("ended");
        social.unblock(other.id);
        em.flush();
        em.clear();
        assertThat(em.find(Friendship.class, f.id)).isNull();
    }

    @Test
    void privateStatsAndPresenceAreHiddenButOwnerSeesThem() {
        other.xp = 1234;
        other.statsPrivacy = "private";
        other.profilePrivacy = "private";
        other.lastSeenAt = Instant.now();
        var card = users.publicCard(other, me, false);
        assertThat(card.get("xp")).isNull();
        assertThat(card.get("level")).isNull();
        assertThat(card.get("userType")).isNull();
        assertThat(card.get("lastSeenAt")).isNull();
        assertThat(users.publicCard(other, other, false).get("xp")).isEqualTo(1234);
    }

    @Test
    void publishedOnlyQuizUsesServerDeadlineAndCannotEarnLateXp() {
        em.createQuery(
            "update Lesson l set l.published=false where l.chapter.id=1"
        ).executeUpdate();
        Lesson lesson = em.find(Lesson.class, 1L);
        lesson.published = true;
        LessonProgress progress = new LessonProgress();
        progress.user = me;
        progress.lesson = lesson;
        progress.completed = true;
        em.persist(progress);
        var quiz = learning.quiz(1);
        assertThat(quiz.get("durationSeconds")).isEqualTo(600);
        assertThat((List<?>) quiz.get("questions")).hasSize(8);
        QuizSession session = em
            .createQuery("select s from QuizSession s where s.user=:u", QuizSession.class)
            .setParameter("u", me)
            .getSingleResult();
        Instant deadline = session.deadline;
        learning.quiz(1);
        assertThat(session.deadline).isEqualTo(deadline);
        session.deadline = Instant.now().minusSeconds(1);
        Map<Long, String> answers = new HashMap<>();
        em.createQuery("select q from Question q where q.lesson.id=1", Question.class)
            .getResultList()
            .forEach((q) -> answers.put(q.id, q.correctOption));
        var result = learning.submitQuiz(1, new Requests.QuizSubmission("late", answers));
        assertThat(result.get("score")).isEqualTo(0);
        assertThat(result.get("xp")).isEqualTo(0);
    }

    @Test
    void onlyPublishedLessonIsEnoughToUnlockNextChapter() {
        em.createQuery("update Lesson l set l.published=false").executeUpdate();
        Lesson first = em.find(Lesson.class, 1L);
        first.published = true;
        em.find(Lesson.class, 4L).published = true;
        LessonProgress progress = new LessonProgress();
        progress.user = me;
        progress.lesson = first;
        progress.completed = true;
        em.persist(progress);
        learning.quiz(1);
        Map<Long, String> answers = new HashMap<>();
        em.createQuery("select q from Question q where q.lesson.id=1", Question.class)
            .getResultList()
            .forEach((q) -> answers.put(q.id, q.correctOption));
        assertThat(
            learning
                .submitQuiz(1, new Requests.QuizSubmission("published-pass", answers))
                .get("passed")
        ).isEqualTo(true);
        assertThat(learning.lesson(4).get("id")).isEqualTo(4L);
    }

    @Test
    void profileSanitizesControlsAndNormalizesBeforeValidation() {
        String nfd = java.text.Normalizer.normalize("Cơ bản", java.text.Normalizer.Form.NFD);
        Requests.Profile request = new Requests.Profile(
            "A\u200BB",
            "bio\u0000\u200B",
            "hearing",
            new Requests.Privacy("public", "friends", "private"),
            nfd
        );
        users.update(request);
        assertThat(me.name).isEqualTo("AB");
        assertThat(me.bio).isEqualTo("bio");
        assertThat(me.curriculumLevel).isEqualTo("Cơ bản");
        assertThat(new Requests.CurriculumLevel(nfd).level()).isEqualTo("Cơ bản");
    }

    @Test
    void retentionDeletesOnlyExpiredFinishedCallContent() {
        CallSession c = active();
        c.status = "ended";
        c.endedAt = Instant.now().minus(Duration.ofDays(31));
        ChatMessage m = new ChatMessage();
        m.call = c;
        m.user = me;
        m.text = "old";
        em.persist(m);
        Notification unread = new Notification();
        unread.user = me;
        unread.type = "test";
        unread.message = "keep";
        unread.createdAt = Instant.now().minus(Duration.ofDays(40));
        em.persist(unread);
        em.flush();
        calls.cleanup();
        em.clear();
        assertThat(em.find(ChatMessage.class, m.id)).isNull();
        assertThat(em.find(Notification.class, unread.id)).isNotNull();
    }

    @Test
    void oversizedBodyRetainsCorsAndSseIsDisabled() throws Exception {
        mvc.perform(
            patch("/api/me")
                .with(jwt().jwt((j) -> j.subject(me.firebaseUid)))
                .header("Origin", "http://localhost:5173")
                .contentType("application/json")
                .content("x".repeat(1048577))
        )
            .andExpect(status().is(413))
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(
            get("/api/calls/" + UUID.randomUUID() + "/events").with(
                jwt().jwt((j) -> j.subject(me.firebaseUid))
            )
        ).andExpect(status().isNotFound());
    }

    @Test
    void unsupportedMediaUses415AndLongPasswordUses401() throws Exception {
        mvc.perform(
            patch("/api/me")
                .with(jwt().jwt((j) -> j.subject(me.firebaseUid)))
                .contentType("text/plain")
                .content("x")
        ).andExpect(status().isUnsupportedMediaType());
        mvc.perform(
            post("/api/auth/login").contentType("application/json")
                .content("{\"email\":\"nobody@example.test\",\"password\":\"" + "x".repeat(73) + "\"}")
        ).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mvc.perform(
            post("/api/auth/login")
                .contentType("application/json")
                .content(
                    "{\"email\":\"nobody@example.test\",\"password\":\"" + "é".repeat(40) + "\"}"
                )
        )
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }
}
