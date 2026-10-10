package com.signmate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import com.signmate.domain.*;
import com.signmate.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.*;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserRepository users;

    @Autowired
    EntityManager em;

    @Autowired
    jakarta.persistence.EntityManagerFactory emf;

    @BeforeEach
    void publishTestCatalog() {
        // Functional tests supply a published fixture; production media gating is tested separately.
        em.createQuery("update Lesson l set l.published=true").executeUpdate();
    }

    // User creation commits independently; all test-owned relations roll back first.
    @org.springframework.test.context.transaction.AfterTransaction
    void removeCommittedUsers() {
        users.deleteAll();
    }

    RequestPostProcessor as(String uid) {
        return jwt().jwt((j) ->
            j
                .subject(uid)
                .claim("name", "User " + uid)
                .claim("email", uid + "@example.test")
        );
    }

    ResultActions send(String user, MockHttpServletRequestBuilder request, Object body)
        throws Exception {
        if (body != null) {
            request.contentType("application/json").content(json.writeValueAsBytes(body));
        }

        return mvc.perform(request.with(as(user)));
    }

    JsonNode body(ResultActions response) throws Exception {
        return json.readTree(
            response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()
        );
    }

    String userId(String name) throws Exception {
        return body(send(name, get("/api/me"), null))
            .get("id")
            .asText();
    }

    Map<String, Object> check(int question, String option, String session) {
        List<String> correct = em
            .createQuery(
                "select q.correctOption from Question q where q.lesson.id=1 and q.position=:position",
                String.class
            )
            .setParameter("position", question)
            .getResultList();
        String selected = correct.isEmpty()
            ? option
            : "A".equals(option)
              ? correct.get(0)
              : "B".equals(option)
                ? "A".equals(correct.get(0))
                    ? "B"
                    : "A"
                : option;

        return Map.of(
            "lessonId",
            1,
            "questionId",
            question,
            "selectedOptionId",
            selected,
            "userSessionId",
            session
        );
    }

    Map<String, Object> finish(String session) {
        return Map.of(
            "lessonId",
            1,
            "userSessionId",
            session,
            "correctCount",
            999,
            "totalQuestions",
            1
        );
    }

    void allCorrect(String user, String session) throws Exception {
        for (int q = 1; q <= 8; q++) {
            body(send(user, post("/api/lessons/check-answer"), check(q, "A", session)));
        }
    }

    @Test
    void theoryCompletionAndPassingAssessmentUpdateDifferentDailyQuests() throws Exception {
        send("study-flow", get("/api/lessons/2/theory"), null).andExpect(status().isForbidden());
        send("study-flow", post("/api/lessons/1/theory/complete"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.theoryCompleted").value(true));
        send("study-flow", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.dailyQuests[0].done").value(true))
            .andExpect(jsonPath("$.dailyQuests[1].done").value(false))
            .andExpect(jsonPath("$.stats.xp").value(0));
        send("study-flow", get("/api/lessons/1/theory"), null).andExpect(
            jsonPath("$.theoryCompleted").value(true)
        );
        send("study-flow", get("/api/lessons/2/theory"), null).andExpect(status().isForbidden());
        allCorrect("study-flow", "pass");
        send("study-flow", post("/api/lessons/finish"), finish("pass")).andExpect(
            jsonPath("$.passed").value(true)
        );
        send("study-flow", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.dailyQuests[0].done").value(true))
            .andExpect(jsonPath("$.dailyQuests[0].xp").value(0))
            .andExpect(jsonPath("$.dailyQuests[1].done").value(true))
            .andExpect(jsonPath("$.dailyQuests[1].xp").value(130));
        send("study-flow", get("/api/lessons/2/theory"), null).andExpect(status().isOk());
    }

    @Test
    void passingLessonTestDoesNotInventTheoryCompletion() throws Exception {
        allCorrect("assessment-only", "pass");
        send("assessment-only", post("/api/lessons/finish"), finish("pass"));
        send("assessment-only", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.dailyQuests[0].done").value(false))
            .andExpect(jsonPath("$.dailyQuests[1].done").value(true));
    }

    @Test
    void nextTheoryOpensEvenWhenItsAssessmentIsUnpublished() throws Exception {
        em.find(Lesson.class, 2L).published = false;
        allCorrect("next-theory", "pass");
        send("next-theory", post("/api/lessons/finish"), finish("pass"));
        send("next-theory", get("/api/learning-path"), null)
            .andExpect(jsonPath("$[0].lessons[1].theoryUnlocked").value(true))
            .andExpect(jsonPath("$[0].lessons[1].published").value(false));
        send("next-theory", get("/api/lessons/2/theory"), null).andExpect(status().isOk());
        send("next-theory", get("/api/lessons/2"), null).andExpect(status().isForbidden());
        send("next-theory", post("/api/lessons/2/theory/complete"), null).andExpect(
            status().isOk()
        );
        send("next-theory", get("/api/learning-path"), null)
            .andExpect(jsonPath("$[0].lessons[2].theoryUnlocked").value(false))
            .andExpect(jsonPath("$[0].quiz.status").value("locked"));
        send("next-theory", get("/api/lessons/3/theory"), null).andExpect(status().isForbidden());
        send("next-theory", post("/api/lessons/3/theory/complete"), null).andExpect(
            status().isForbidden()
        );
        send("next-theory", get("/api/lessons/3"), null).andExpect(status().isForbidden());
    }

    @Test
    void healthIsPublicButDataRequiresAuthentication() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/me").header("Authorization", "Bearer forged")).andExpect(
            status().isUnauthorized()
        );
    }

    @Test
    void signsQuestUsesVerifiedConsecutiveAnswersAndDoesNotDoubleAward() throws Exception {
        for (int q = 1; q <= 4; q++) {
            send("quest-signs", post("/api/lessons/check-answer"), check(q, "A", "streak"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventType").doesNotExist());
        }

        send("quest-signs", post("/api/lessons/check-answer"), check(5, "A", "streak"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventType").value("signs"))
            .andExpect(jsonPath("$.correctStreak").value(5));
        send("quest-signs", post("/api/lessons/check-answer"), check(5, "A", "streak"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.eventType").doesNotExist());
        JsonNode dashboard = body(send("quest-signs", get("/api/dashboard"), null));

        assertThat(dashboard.get("dailyQuests").toString()).doesNotContain("Luyện tập AI");
        assertThat(dashboard.get("dailyQuests").get(2).get("done").asBoolean()).isTrue();
        AppUser user = users.findByFirebaseUid("quest-signs").orElseThrow();

        assertThat(user.xp).isZero();
        assertThat(
            em
                .createQuery(
                    "select count(e) from XpEvent e where e.user=:u and e.source='signs'",
                    Long.class
                )
                .setParameter("u", user)
                .getSingleResult()
        ).isEqualTo(1L);
    }

    @Test
    void wrongAnswerResetsConsecutiveSignsQuest() throws Exception {
        for (int q = 1; q <= 8; q++) {
            send(
                "quest-reset",
                post("/api/lessons/check-answer"),
                check(q, q == 4 ? "B" : "A", "reset")
            )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventType").doesNotExist());
        }

        JsonNode dashboard = body(send("quest-reset", get("/api/dashboard"), null));

        assertThat(dashboard.get("dailyQuests").get(2).get("done").asBoolean()).isFalse();
    }

    @Test
    void corsAllowsFrontendAndRejectsUnknownOrigin() throws Exception {
        mvc.perform(
            options("/api/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET")
        )
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(
            options("/api/me")
                .header("Origin", "https://untrusted.example")
                .header("Access-Control-Request-Method", "GET")
        ).andExpect(status().isForbidden());
    }

    @Test
    void quizSubmissionRateLimitUsesServerHistory() throws Exception {
        userId("quiz-limit");
        AppUser user = users.findByFirebaseUid("quiz-limit").orElseThrow();

        for (int i = 0; i < 10; i++) {
            QuizAttempt quiz = new QuizAttempt();

            quiz.user = user;
            quiz.chapter = em.find(Chapter.class, 1L);
            quiz.sessionKey = "limit-" + i;
            em.persist(quiz);
        }

        em.flush();
        send(
            "quiz-limit",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "new", "answers", Map.of())
        )
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("QUIZ_RATE_LIMIT"));
    }

    @Test
    void pathUsesAtMostFiveSqlStatements() throws Exception {
        userId("path-queries");
        em.flush();
        em.clear();
        var statistics = emf.unwrap(org.hibernate.SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);
        statistics.clear();

        try {
            send("path-queries", get("/api/learning-path"), null).andExpect(status().isOk());
            assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(5);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void firstLessonUsesPositionInsteadOfIdAndNextChapterNeedsPassedQuiz() throws Exception {
        userId("unlock");
        Lesson first = em.find(Lesson.class, 1L),
            second = em.find(Lesson.class, 2L);

        first.position = 20;
        em.flush();
        second.position = 1;
        em.flush();
        first.position = 2;
        em.flush();
        send("unlock", get("/api/lessons/2"), null).andExpect(status().isOk());
        send("unlock", get("/api/lessons/1"), null).andExpect(status().isForbidden());
        send("unlock", get("/api/lessons/4"), null).andExpect(status().isForbidden());
        QuizAttempt quiz = new QuizAttempt();

        quiz.user = users.findByFirebaseUid("unlock").orElseThrow();
        quiz.chapter = em.find(Chapter.class, 1L);
        quiz.sessionKey = "unlock-test";
        quiz.score = 69;
        quiz.reviewJson = "[]";
        em.persist(quiz);
        em.flush();
        send("unlock", get("/api/lessons/4"), null).andExpect(status().isForbidden());
        quiz.score = 70;
        em.flush();
        send("unlock", get("/api/lessons/4"), null).andExpect(status().isOk());
    }

    @Test
    void xpBoundariesAndCurriculumAreIndependent() throws Exception {
        userId("levels");
        AppUser user = users.findByFirebaseUid("levels").orElseThrow();

        for (int xp : new int[] { 999, 1000, 4999, 5000 }) {
            user.xp = xp;
            em.flush();
            JsonNode stats = body(send("levels", get("/api/me/stats"), null));

            assertThat(stats.get("xpLevel").asInt()).isEqualTo(1 + xp / 1000);
            assertThat(stats.get("xpTarget").asInt()).isEqualTo((1 + xp / 1000) * 1000);
            assertThat(stats.get("xpRemaining").asInt()).isEqualTo((1 + xp / 1000) * 1000 - xp);
            assertThat(stats.has("level")).isFalse();
            assertThat(stats.has("nextLevel")).isFalse();
            assertThat(stats.has("weeklyRank")).isTrue();
            assertThat(stats.has("allTimeRank")).isTrue();
        }

        send("levels", patch("/api/me/curriculum-level"), Map.of("level", "Nâng cao"))
            .andExpect(jsonPath("$.curriculumLevel").value("Nâng cao"))
            .andExpect(jsonPath("$.hasSetLevel").value(true))
            .andExpect(jsonPath("$.firebaseUid").doesNotExist());
        send("levels", patch("/api/me/curriculum-level"), Map.of("level", "Invalid")).andExpect(
            status().isBadRequest()
        );
    }

    @Test
    void syncIsIdempotentAndProfilePersists() throws Exception {
        String id = userId("alice");

        assertThat(
            body(send("alice", post("/api/auth/sync"), null))
                .get("id")
                .asText()
        ).isEqualTo(id);
        Map<String, Object> profile = Map.of(
            "name",
            "Học viên",
            "bio",
            "Xin chào",
            "userType",
            "deaf",
            "privacy",
            Map.of("profile", "private", "friendList", "friends", "stats", "private")
        );

        send("alice", patch("/api/me"), profile)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Học viên"));
        send("alice", get("/api/me"), null).andExpect(jsonPath("$.privacy.stats").value("private"));
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void profileAndAnswerValidationRejectMalformedPayloads() throws Exception {
        send("alice", post("/api/lessons/check-answer"), check(1, "E", "s")).andExpect(
            status().isBadRequest()
        );
        send("alice", post("/api/lessons/check-answer"), Map.of("lessonId", 1)).andExpect(
            status().isBadRequest()
        );
        send(
            "alice",
            post("/api/lessons/check-answer"),
            Map.of(
                "lessonId",
                1,
                "questionId",
                1,
                "selectedOptionId",
                "A",
                "userSessionId",
                "s",
                "xp",
                999
            )
        ).andExpect(status().isBadRequest());
        send("alice", get("/api/calls/not-a-uuid"), null).andExpect(status().isBadRequest());
    }

    @Test
    void lessonCatalogHidesAnswerKeysAndEnforcesUnlocks() throws Exception {
        JsonNode lesson = body(send("alice", get("/api/lessons/1"), null));

        assertThat(lesson.get("questions").size()).isEqualTo(8);
        assertThat(lesson.toString()).doesNotContain("correctOption", "correctAnswer");
        send("alice", get("/api/lessons/2"), null).andExpect(status().isForbidden());
        send("alice", get("/api/chapters/1/quiz"), null).andExpect(status().isForbidden());
        send("alice", get("/api/lessons/999"), null).andExpect(status().isNotFound());
        send("alice", get("/api/learning-path"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].done").value(0));
    }

    @Test
    void duplicateAnswersCannotRestoreHeartsOrChangeChoice() throws Exception {
        send("alice", post("/api/lessons/check-answer"), check(1, "B", "s")).andExpect(
            jsonPath("$.hearts").value(4)
        );
        send("alice", post("/api/lessons/check-answer"), check(1, "B", "s")).andExpect(
            jsonPath("$.hearts").value(4)
        );
        send("alice", post("/api/lessons/check-answer"), check(1, "A", "s")).andExpect(
            status().isConflict()
        );
        send("alice", post("/api/lessons/check-answer"), check(99, "A", "s")).andExpect(
            status().isNotFound()
        );
    }

    @Test
    void cannotFinishAnIncompleteOrForeignAttempt() throws Exception {
        body(send("alice", post("/api/lessons/check-answer"), check(1, "A", "shared")));
        send("alice", post("/api/lessons/finish"), finish("shared")).andExpect(
            status().isConflict()
        );
        send("bob", post("/api/lessons/finish"), finish("shared")).andExpect(status().isNotFound());
    }

    @Test
    void finishScoresServerAnswersAndAwardsXpOnlyOnce() throws Exception {
        allCorrect("alice", "first");
        JsonNode result = body(send("alice", post("/api/lessons/finish"), finish("first")));

        assertThat(result.get("score").asInt()).isEqualTo(100);
        assertThat(result.get("xp").asInt()).isEqualTo(130);
        body(send("alice", post("/api/lessons/finish"), finish("first")));
        allCorrect("alice", "retake");
        JsonNode retake = body(send("alice", post("/api/lessons/finish"), finish("retake")));

        assertThat(retake.get("xp").asInt()).isEqualTo(16);
        assertThat(retake.get("xpReason").asText()).isEqualTo("REPLAY");
        send("alice", get("/api/me/stats"), null)
            .andExpect(jsonPath("$.xp").value(146))
            .andExpect(jsonPath("$.lessonsLearned").value(1))
            .andExpect(jsonPath("$.streak").value(1))
            .andExpect(jsonPath("$.xpToday").value(146));
        send("alice", get("/api/lessons/2"), null).andExpect(status().isOk());
        send("alice", get("/api/leaderboard"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.entries[0].weeklyXp").value(146));
    }

    @Test
    void exhaustedHeartsCloseAttemptAndDoNotAwardXp() throws Exception {
        for (int i = 1; i <= 5; i++) {
            body(send("alice", post("/api/lessons/check-answer"), check(i, "B", "failed")));
        }

        send("alice", post("/api/lessons/check-answer"), check(6, "A", "failed")).andExpect(
            status().isConflict()
        );
        send("alice", post("/api/lessons/finish"), finish("failed"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.passed").value(false))
            .andExpect(jsonPath("$.xp").value(0));
        assertThat(users.findByFirebaseUid("alice").orElseThrow().streak).isEqualTo(1);
    }

    @Test
    void quizRequiresExactQuestionSetAndRewardsOnce() throws Exception {
        userId("alice");
        AppUser alice = users.findByFirebaseUid("alice").orElseThrow();

        for (long i = 1; i <= 3; i++) {
            LessonProgress p = new LessonProgress();

            p.user = alice;
            p.lesson = em.find(Lesson.class, i);
            p.completed = true;
            p.xpAwarded = true;
            em.persist(p);
        }

        JsonNode quiz = body(send("alice", get("/api/chapters/1/quiz"), null));
        long questionId = quiz.get("questions").get(0).get("id").asLong();

        send(
            "bob",
            post("/api/chapters/1/quiz/check-answer"),
            Map.of("questionId", questionId, "selectedOptionId", "A")
        ).andExpect(status().isNotFound());
        send(
            "alice",
            post("/api/chapters/1/quiz/check-answer"),
            Map.of("questionId", questionId, "selectedOptionId", "A")
        ).andExpect(status().isNotFound());
        send(
            "alice",
            post("/api/chapters/1/quiz/check-answer"),
            Map.of("questionId", questionId, "selectedOptionId", "B")
        ).andExpect(status().isNotFound());
        send(
            "alice",
            post("/api/chapters/1/quiz/check-answer"),
            Map.of("questionId", 99999, "selectedOptionId", "A")
        ).andExpect(status().isNotFound());
        send(
            "alice",
            post("/api/chapters/1/quiz/check-answer"),
            Map.of("questionId", questionId, "selectedOptionId", "E")
        ).andExpect(status().isNotFound());
        assertThat(alice.xp).isZero();
        assertThat(
            em.createQuery("select count(a) from QuizAttempt a", Long.class).getSingleResult()
        ).isZero();
        Map<String, String> answers = new LinkedHashMap<>();

        quiz.get("questions").forEach((q) ->
            answers.put(
                q.get("id").asText(),
                em.find(Question.class, q.get("id").asLong()).correctOption
            )
        );
        send(
            "alice",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "q", "answers", Map.of("99999", "A"))
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        send(
            "alice",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "empty", "answers", Map.of())
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").value(0))
            .andExpect(jsonPath("$.xp").value(0))
            .andExpect(jsonPath("$.review[0].selectedOptionId").value(""));
        send("alice", get("/api/chapters/1/quiz"), null).andExpect(status().isOk());
        JsonNode partial = body(
            send(
                "alice",
                post("/api/chapters/1/quiz/submit"),
                Map.of(
                    "userSessionId",
                    "partial",
                    "answers",
                    Map.of(String.valueOf(questionId), "A")
                )
            )
        );

        assertThat(partial.get("correctCount").asInt()).isEqualTo(1);
        assertThat(partial.get("totalQuestions").asInt()).isEqualTo(quiz.get("questions").size());
        assertThat(partial.get("score").asInt()).isEqualTo(
            (int) Math.round(100.0 / quiz.get("questions").size())
        );
        send(
            "alice",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "partial", "answers", answers)
        ).andExpect(jsonPath("$.correctCount").value(1));
        send("alice", get("/api/chapters/1/quiz"), null).andExpect(status().isOk());
        send(
            "alice",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "q", "answers", answers)
        )
            .andExpect(jsonPath("$.score").value(100))
            .andExpect(jsonPath("$.xp").value(100));
        send("alice", get("/api/chapters/1/quiz"), null).andExpect(status().isOk());
        send(
            "alice",
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "q2", "answers", answers)
        ).andExpect(jsonPath("$.xp").value(0));
        send("alice", get("/api/chapters/1/quiz/result"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(quiz.get("questions").size()))
            .andExpect(jsonPath("$.questions[0].options[0].title").exists());
    }

    String friendship() throws Exception {
        String bob = userId("bob");

        userId("alice");

        return body(send("alice", post("/api/friends/requests"), Map.of("userId", bob)))
            .get("friendshipId")
            .asText();
    }

    @Test
    void friendshipRequiresRecipientConsentAndEnforcesOwnership() throws Exception {
        String id = friendship();

        send("alice", patch("/api/friends/requests/" + id), Map.of("action", "accept")).andExpect(
            status().isForbidden()
        );
        send("mallory", delete("/api/friends/" + id), null).andExpect(status().isForbidden());
        send("bob", patch("/api/friends/requests/" + id), Map.of("action", "accept")).andExpect(
            status().isOk()
        );
        send("alice", get("/api/friends"), null).andExpect(jsonPath("$[0].name").value("User bob"));
        send("bob", get("/api/friends"), null).andExpect(jsonPath("$[0].name").value("User alice"));
        send("alice", delete("/api/friends/" + id), null).andExpect(status().isNoContent());
        send("bob", get("/api/friends"), null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rejectedRequestsHaveCooldownAndBoundedRecipientUndo() throws Exception {
        String id = friendship();
        String alice = userId("alice"),
            bob = userId("bob");

        send("bob", patch("/api/friends/requests/" + id), Map.of("action", "reject")).andExpect(
            status().isOk()
        );
        send("alice", post("/api/friends/requests"), Map.of("userId", bob))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REQUEST_COOLDOWN"));
        send("alice", post("/api/friends/requests/" + id + "/undo-rejection"), null).andExpect(
            status().isNotFound()
        );
        Friendship f = em.find(Friendship.class, UUID.fromString(id));

        f.rejectedAt = java.time.Instant.now().minusSeconds(31);
        em.flush();
        send("bob", post("/api/friends/requests/" + id + "/undo-rejection"), null)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("UNDO_EXPIRED"));
        f.rejectedAt = java.time.Instant.now().minusSeconds(8 * 86400);
        em.flush();
        send("bob", post("/api/friends/requests"), Map.of("userId", alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("pending"));
    }

    @Test
    void crossedRequestsAcceptAndBlocksPreventDiscoveryAndInvites() throws Exception {
        String id = friendship();
        String alice = userId("alice"),
            bob = userId("bob");

        send("bob", post("/api/friends/requests"), Map.of("userId", alice)).andExpect(
            jsonPath("$.status").value("accepted")
        );
        send("alice", post("/api/blocks"), Map.of("userId", bob)).andExpect(status().isOk());
        send("alice", get("/api/users/search?q=User"), null).andExpect(
            jsonPath("$.length()").value(0)
        );
        send("bob", post("/api/friends/requests"), Map.of("userId", alice))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("USER_BLOCKED"));
        send("bob", post("/api/calls"), Map.of("partnerId", alice, "topic", "Gia đình")).andExpect(
            status().isForbidden()
        );
        send("bob", get("/api/users/" + alice + "/profile"), null).andExpect(
            status().isForbidden()
        );
        send("alice", delete("/api/blocks/" + bob), null).andExpect(status().isNoContent());
        send("bob", post("/api/friends/requests"), Map.of("userId", alice)).andExpect(
            status().isOk()
        );
        assertThat(em.find(Friendship.class, UUID.fromString(id))).isNull();
        send("bob", get("/api/friends?state=pending"), null).andExpect(status().isOk());
    }

    @Test
    void profileAndFriendListPrivacyAndDailyRequestCapAreEnforced() throws Exception {
        String alice = userId("alice"),
            bob = userId("bob");
        AppUser owner = users.findByFirebaseUid("alice").orElseThrow();

        owner.profilePrivacy = "private";
        owner.friendListPrivacy = "private";
        em.flush();
        send("bob", get("/api/users/" + alice + "/profile"), null).andExpect(
            status().isForbidden()
        );
        send("bob", get("/api/users/" + alice + "/friends"), null).andExpect(
            status().isForbidden()
        );
        send("alice", get("/api/users/" + alice + "/profile"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").doesNotExist());
        for (int i = 0; i < 30; i++) {
            FriendRequestEvent event = new FriendRequestEvent();

            event.sender = owner;
            em.persist(event);
        }

        em.flush();
        send("alice", post("/api/friends/requests"), Map.of("userId", bob))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("FRIEND_REQUEST_LIMIT"));
    }

    @Test
    void notificationReadAllIncludesRowsOutsidePreviewAndIsUserScoped() throws Exception {
        userId("alice");
        userId("bob");
        AppUser alice = users.findByFirebaseUid("alice").orElseThrow();
        AppUser bob = users.findByFirebaseUid("bob").orElseThrow();

        for (int i = 0; i < 106; i++) {
            Notification note = new Notification();

            note.user = i == 105 ? bob : alice;
            note.type = "info";
            note.message = "Thông báo thử nghiệm";
            em.persist(note);
        }

        em.flush();
        assertThat(body(send("alice", get("/api/notifications"), null)).size()).isEqualTo(100);
        send("alice", get("/api/notifications/unread-count"), null).andExpect(
            jsonPath("$.count").value(105)
        );
        send("alice", patch("/api/notifications/read-all"), null).andExpect(
            jsonPath("$.updated").value(105)
        );
        em.clear();
        send("alice", get("/api/notifications/unread-count"), null).andExpect(
            jsonPath("$.count").value(0)
        );
        send("bob", get("/api/notifications/unread-count"), null).andExpect(
            jsonPath("$.count").value(1)
        );
        send("alice", patch("/api/notifications/read-all"), null).andExpect(
            jsonPath("$.updated").value(0)
        );
    }

    @Test
    void notificationIsPrivateAndCanBeMarkedRead() throws Exception {
        friendship();
        String id = body(send("bob", get("/api/notifications"), null))
            .get(0)
            .get("id")
            .asText();

        send("alice", patch("/api/notifications/" + id + "/read"), null).andExpect(
            status().isNotFound()
        );
        send("bob", patch("/api/notifications/" + id + "/read"), null).andExpect(
            jsonPath("$.read").value(true)
        );
    }

    @Test
    void friendRequestDirectionAndResendingAfterRejectionAreServerOwned() throws Exception {
        String id = friendship();

        send("alice", get("/api/friends/requests?direction=incoming"), null).andExpect(
            jsonPath("$.length()").value(0)
        );
        send("alice", get("/api/friends/requests?direction=outgoing"), null).andExpect(
            jsonPath("$[0].friendshipId").value(id)
        );
        send("bob", get("/api/friends/requests"), null).andExpect(
            jsonPath("$[0].direction").value("incoming")
        );
        send("bob", get("/api/friends/requests?direction=invalid"), null).andExpect(
            status().isConflict()
        );
        body(send("bob", patch("/api/friends/requests/" + id), Map.of("action", "reject")));
        send("bob", post("/api/friends/requests"), Map.of("userId", userId("alice")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REQUEST_COOLDOWN"));
        body(send("bob", post("/api/friends/requests/" + id + "/undo-rejection"), null));
        send("bob", get("/api/friends/requests"), null).andExpect(
            jsonPath("$[0].direction").value("incoming")
        );
    }

    @Test
    void friendDtoIncludesMutualFriendsAndRateLimitedPresence() throws Exception {
        String ab = friendship();

        body(send("bob", patch("/api/friends/requests/" + ab), Map.of("action", "accept")));
        String charlie = userId("charlie");

        for (String name : List.of("alice", "bob")) {
            String id = body(send(name, post("/api/friends/requests"), Map.of("userId", charlie)))
                .get("friendshipId")
                .asText();

            body(send("charlie", patch("/api/friends/requests/" + id), Map.of("action", "accept")));
        }

        JsonNode first = body(send("bob", post("/api/me/presence"), null));

        assertThat(first.get("updated").asBoolean()).isTrue();
        JsonNode duplicate = body(send("bob", post("/api/me/presence"), null));

        assertThat(duplicate.get("updated").asBoolean()).isFalse();
        assertThat(duplicate.get("lastSeenAt")).isEqualTo(first.get("lastSeenAt"));
        JsonNode friends = body(send("alice", get("/api/friends"), null));
        JsonNode bob = null;

        for (JsonNode friend : friends) {
            if (friend.get("name").asText().equals("User bob")) {
                bob = friend;
            }
        }

        assertThat(bob).isNotNull();
        assertThat(bob.get("mutualFriends").asInt()).isEqualTo(1);
        assertThat(bob.get("isOnline").asBoolean()).isTrue();
        AppUser user = users.findByFirebaseUid("bob").orElseThrow();

        user.lastSeenAt = java.time.Instant.now().minusSeconds(91);
        em.flush();
        send("alice", get("/api/users/search?q=bob"), null)
            .andExpect(jsonPath("$[0].isOnline").value(false))
            .andExpect(jsonPath("$[0].mutualFriends").value(1));
    }

    String call() throws Exception {
        String friendship = friendship();

        body(send("bob", patch("/api/friends/requests/" + friendship), Map.of("action", "accept")));
        String bob = userId("bob");

        return body(
            send("alice", post("/api/calls"), Map.of("partnerId", bob, "topic", "Gia đình"))
        )
            .get("id")
            .asText();
    }

    @Test
    void callLifecycleProtectsSignalsMessagesReviewsAndReports() throws Exception {
        String id = call();

        send("alice", patch("/api/calls/" + id), Map.of("action", "accept")).andExpect(
            status().isForbidden()
        );
        send("mallory", get("/api/calls/" + id), null).andExpect(status().isNotFound());
        send("alice", post("/api/calls/" + id + "/messages"), Map.of("text", "Xin chào")).andExpect(
            status().isConflict()
        );
        body(send("bob", patch("/api/calls/" + id), Map.of("action", "accept")));
        body(
            send(
                "alice",
                post("/api/calls/" + id + "/signals"),
                Map.of("type", "offer", "payload", "{\"sdp\":\"test\"}")
            )
        );
        send("bob", get("/api/calls/" + id + "/signals"), null).andExpect(
            jsonPath("$[0].type").value("offer")
        );
        send("alice", get("/api/calls/" + id + "/signals"), null).andExpect(
            jsonPath("$.length()").value(0)
        );
        send("mallory", get("/api/calls/" + id + "/signals"), null).andExpect(
            status().isNotFound()
        );
        body(send("alice", post("/api/calls/" + id + "/messages"), Map.of("text", "Xin chào")));
        send("bob", get("/api/calls/" + id + "/messages"), null).andExpect(
            jsonPath("$[0].text").value("Xin chào")
        );
        send("mallory", post("/api/calls/" + id + "/reports"), Map.of("reason", "test")).andExpect(
            status().isNotFound()
        );
        body(send("alice", post("/api/calls/" + id + "/end"), null));
        body(send("alice", post("/api/calls/" + id + "/end"), null));
        send(
            "bob",
            post("/api/calls/" + id + "/reviews"),
            Map.of("rating", 5, "comment", "Tốt")
        ).andExpect(status().isOk());
        send(
            "bob",
            post("/api/calls/" + id + "/reviews"),
            Map.of("rating", 6, "comment", "test")
        ).andExpect(status().isBadRequest());
        send("bob", post("/api/calls/" + id + "/messages"), Map.of("text", "late")).andExpect(
            status().isConflict()
        );
    }

    @Test
    void matchmakingPairsDistinctUsersAndSupportsCancellation() throws Exception {
        send(
            "alice",
            post("/api/matching"),
            Map.of("topics", List.of("Du lịch", "Gia đình"))
        ).andExpect(jsonPath("$.status").value("waiting"));
        JsonNode match = body(
            send("bob", post("/api/matching"), Map.of("topics", List.of("Du lịch")))
        );

        assertThat(match.get("status").asText()).isEqualTo("matched");
        String id = match.get("call").get("id").asText();

        assertThat(match.get("call").get("status").asText()).isEqualTo("active");
        assertThat(match.get("call").get("commonTopics").get(0).asText()).isEqualTo("Du lịch");
        send("alice", post("/api/matching"), Map.of("topics", List.of("Du lịch"))).andExpect(
            jsonPath("$.call.id").value(id)
        );
        send("charlie", post("/api/matching"), Map.of("topics", List.of("Du lịch"))).andExpect(
            jsonPath("$.status").value("waiting")
        );
        send("alice", delete("/api/matching"), null).andExpect(status().isNoContent());
        send("bob", get("/api/calls/" + id), null).andExpect(jsonPath("$.status").value("ended"));
    }

    @Test
    void replayXpIsCappedAndHeartsAreSharedAcrossSessions() throws Exception {
        allCorrect("replay", "first");
        send("replay", post("/api/lessons/check-answer"), check(8, "A", "first")).andExpect(
            jsonPath("$.xpPreview").value(130)
        );
        send("replay", post("/api/lessons/finish"), finish("first"))
            .andExpect(jsonPath("$.xp").value(130))
            .andExpect(jsonPath("$.xpReason").value("FIRST"));
        int[] awards = { 16, 16, 16, 12, 0 };

        for (int i = 0; i < awards.length; i++) {
            String session = "repeat-" + i;

            allCorrect("replay", session);
            send("replay", post("/api/lessons/finish"), finish(session))
                .andExpect(jsonPath("$.xp").value(awards[i]))
                .andExpect(jsonPath("$.xpReason").value(i < 3 ? "REPLAY" : "CAPPED"));
        }

        assertThat(users.findByFirebaseUid("replay").orElseThrow().xp).isEqualTo(190);
        for (int i = 0; i < 5; i++) {
            body(send("hearts", post("/api/lessons/check-answer"), check(1, "B", "new-" + i)));
        }

        send("hearts", post("/api/lessons/check-answer"), check(1, "A", "no-hearts"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("NO_HEARTS"))
            .andExpect(jsonPath("$.nextHeartAt").exists());
        AppUser user = users.findByFirebaseUid("hearts").orElseThrow();

        user.heartsUpdatedAt = java.time.Instant.now().minusSeconds(31 * 60);
        em.flush();
        send("hearts", post("/api/lessons/check-answer"), check(1, "A", "regenerated")).andExpect(
            jsonPath("$.hearts").value(1)
        );
    }

    @Test
    void practiceDailyLimitCountsUniqueStartedSessionsAndFinishIsIdempotent() throws Exception {
        String id = null;

        for (int i = 0; i < 5; i++) {
            id = body(
                send(
                    "practice-limit",
                    post("/api/practice/sessions"),
                    Map.of("userSessionId", "p-" + i, "sign", "A")
                )
            )
                .get("id")
                .asText();
        }

        send(
            "practice-limit",
            post("/api/practice/sessions"),
            Map.of("userSessionId", "p-4", "sign", "A")
        ).andExpect(status().isOk());
        send(
            "practice-limit",
            post("/api/practice/sessions"),
            Map.of("userSessionId", "sixth", "sign", "A")
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PRACTICE_DAILY_LIMIT"));
        for (int i = 0; i < 2; i++) {
            send(
                "practice-limit",
                post("/api/practice/sessions/" + id + "/finish"),
                null
            ).andExpect(jsonPath("$.xp").value(0));
        }

        AppUser user = users.findByFirebaseUid("practice-limit").orElseThrow();

        assertThat(user.xp).isEqualTo(0);
        assertThat(user.streak).isEqualTo(1);
    }

    @Test
    void practiceDoesNotInventAiScoresAndIsUserScoped() throws Exception {
        String id = body(
            send(
                "alice",
                post("/api/practice/sessions"),
                Map.of("userSessionId", "p", "sign", "Xin chào")
            )
        )
            .get("id")
            .asText();

        send("bob", post("/api/practice/sessions/" + id + "/finish"), null).andExpect(
            status().isNotFound()
        );
        send("alice", post("/api/practice/sessions/" + id + "/finish"), null)
            .andExpect(jsonPath("$.aiStatus").value("not_configured"))
            .andExpect(jsonPath("$.xp").value(0));
        send("alice", post("/api/practice/analyze"), null).andExpect(
            status().isServiceUnavailable()
        );
    }

    @Test
    void statsAndLeaderboardHandleEmptyHistoryAndRespectPrivacy() throws Exception {
        send("alice", get("/api/me/stats"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.weeklyXp").value(0));
        send("alice", get("/api/dashboard"), null).andExpect(status().isOk());
        userId("bob");
        AppUser bob = users.findByFirebaseUid("bob").orElseThrow();

        bob.statsPrivacy = "private";
        bob.xp = 9999;
        send("alice", get("/api/leaderboard?scope=level&limit=10"), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.entries.length()").value(1));
        send("alice", get("/api/leaderboard?limit=101"), null)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void historyIsNinetyDaysUserScopedAndSplitsMidnight() throws Exception {
        userId("alice");
        userId("bob");
        AppUser alice = users.findByFirebaseUid("alice").orElseThrow(),
            bob = users.findByFirebaseUid("bob").orElseThrow();
        var zone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        var today = java.time.LocalDate.now(zone);
        var midnight = today.atStartOfDay(zone).toInstant();
        XpEvent mine = new XpEvent();

        mine.user = alice;
        mine.amount = 75;
        mine.source = "test";
        mine.createdAt = midnight.plusSeconds(10);
        em.persist(mine);
        XpEvent theirs = new XpEvent();

        theirs.user = bob;
        theirs.amount = 900;
        theirs.source = "test";
        theirs.createdAt = midnight.plusSeconds(10);
        em.persist(theirs);
        PracticeSession session = new PracticeSession();

        session.user = alice;
        session.sessionKey = "midnight";
        session.sign = "Xin chào";
        session.startedAt = midnight.minusSeconds(120);
        session.finishedAt = midnight.plusSeconds(180);
        em.persist(session);
        PracticeSession pending = new PracticeSession();

        pending.user = alice;
        pending.sessionKey = "pending";
        pending.sign = "Xin chào";
        pending.startedAt = midnight;
        em.persist(pending);
        em.flush();
        JsonNode stats = body(send("alice", get("/api/me/stats"), null));
        JsonNode history = stats.get("activityHistory");

        assertThat(history.size()).isEqualTo(90);
        assertThat(history.get(89).get("date").asText()).isEqualTo(today.toString());
        assertThat(history.get(89).get("xp").asInt()).isEqualTo(75);
        assertThat(history.get(89).get("studySeconds").asInt()).isEqualTo(180);
        assertThat(history.get(88).get("studySeconds").asInt()).isEqualTo(120);
        assertThat(stats.get("aiAccuracyHistory").isEmpty()).isTrue();
    }

    @Test
    void accountDeletionRequiresRecentAuthAndKeepsOtherUsers() throws Exception {
        String call = call();

        body(send("bob", patch("/api/calls/" + call), Map.of("action", "accept")));
        body(send("alice", post("/api/calls/" + call + "/messages"), Map.of("text", "Hello")));
        body(
            send(
                "alice",
                post("/api/calls/" + call + "/signals"),
                Map.of("type", "offer", "payload", "{}")
            )
        );
        body(send("alice", post("/api/lessons/check-answer"), check(1, "A", "delete-test")));
        body(
            send(
                "alice",
                post("/api/practice/sessions"),
                Map.of("userSessionId", "delete-test", "sign", "Xin chào")
            )
        );
        AppUser bob = users.findByFirebaseUid("bob").orElseThrow();

        bob.xp = 123;
        em.flush();
        send("alice", delete("/api/me"), null).andExpect(status().isForbidden());
        mvc.perform(
            delete("/api/me").with(
                jwt().jwt((j) ->
                    j
                        .subject("alice")
                        .claim(
                            "auth_time",
                            java.time.Instant.now().minusSeconds(600).getEpochSecond()
                        )
                )
            )
        ).andExpect(status().isForbidden());
        mvc.perform(
            delete("/api/me").with(
                jwt().jwt((j) ->
                    j.subject("alice").claim("auth_time", java.time.Instant.now().getEpochSecond())
                )
            )
        ).andExpect(status().isNoContent());
        assertThat(users.findByFirebaseUid("alice")).isEmpty();
        assertThat(users.findByFirebaseUid("bob").orElseThrow().xp).isEqualTo(123);
        assertThat(
            em.createQuery("select count(c) from CallSession c", Long.class).getSingleResult()
        ).isZero();
        assertThat(
            em.createQuery("select count(l) from Lesson l", Long.class).getSingleResult()
        ).isPositive();
    }

    @Test
    void lastAnswerCanExhaustHeartsWithoutCompletingLesson() throws Exception {
        for (int i = 1; i <= 8; i++) {
            body(
                send(
                    "alice",
                    post("/api/lessons/check-answer"),
                    check(i, i <= 3 ? "A" : "B", "last-heart")
                )
            );
        }

        send("alice", post("/api/lessons/finish"), finish("last-heart"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.passed").value(false))
            .andExpect(jsonPath("$.xp").value(0))
            .andExpect(jsonPath("$.xpPreviouslyAwarded").value(false));
        send("alice", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.chapters[0].done").value(0))
            .andExpect(jsonPath("$.dailyQuests[0].done").value(false));
        send("alice", get("/api/lessons/2"), null).andExpect(status().isForbidden());
    }

    @Test
    void dashboardOwnsCurriculumLevelsAndDailyQuestResults() throws Exception {
        send(
            "alice",
            patch("/api/me"),
            Map.of(
                "name",
                "Alice",
                "bio",
                "",
                "userType",
                "hearing",
                "privacy",
                Map.of("profile", "public", "friendList", "friends", "stats", "public"),
                "curriculumLevel",
                "Trung cấp"
            )
        ).andExpect(status().isOk());
        send("alice", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.curriculumLevel").value("Trung cấp"))
            .andExpect(jsonPath("$.xpLevel").value(1))
            .andExpect(jsonPath("$.xpRemaining").value(1000))
            .andExpect(jsonPath("$.dailyQuests[0].done").value(false));
        allCorrect("alice", "quest");
        body(send("alice", post("/api/lessons/finish"), finish("quest")));
        send("alice", get("/api/dashboard"), null)
            .andExpect(jsonPath("$.xpRemaining").value(870))
            .andExpect(jsonPath("$.chapters[0].done").value(1))
            .andExpect(jsonPath("$.stats.lessonsLearned").value(1))
            .andExpect(jsonPath("$.dailyQuests[0].done").value(false))
            .andExpect(jsonPath("$.dailyQuests[0].xp").value(0))
            .andExpect(jsonPath("$.dailyQuests[1].done").value(true))
            .andExpect(jsonPath("$.dailyQuests[1].xp").value(130));
    }

    @Test
    void errorResponsesExposeStableCodesWithoutDependingOnMessages() throws Exception {
        send("alice", get("/api/lessons/2"), null)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.code").value("LESSON_LOCKED"));
        send("alice", get("/api/chapters/1/quiz"), null).andExpect(
            jsonPath("$.code").value("QUIZ_LOCKED")
        );
        send("alice", get("/api/lessons/9999"), null).andExpect(
            jsonPath("$.code").value("NOT_FOUND")
        );
        body(send("alice", post("/api/lessons/check-answer"), check(1, "A", "codes")));
        send("alice", post("/api/lessons/check-answer"), check(1, "B", "codes")).andExpect(
            jsonPath("$.code").value("ALREADY_ANSWERED")
        );
        String bob = userId("bob");

        send("alice", post("/api/calls"), Map.of("partnerId", bob, "topic", "Gia đình")).andExpect(
            jsonPath("$.code").value("NOT_FRIENDS")
        );
    }

    @Test
    void weeklyRanksAndPreviousRanksUseServerEvents() throws Exception {
        userId("alice");
        userId("bob");
        AppUser alice = users.findByFirebaseUid("alice").orElseThrow(),
            bob = users.findByFirebaseUid("bob").orElseThrow();
        var start = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            .atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .toInstant();

        alice.createdAt = start.minusSeconds(1209600);
        bob.createdAt = alice.createdAt;
        alice.xp = 450;
        bob.xp = 300;
        for (Object[] data : List.of(
            new Object[] { alice, 100, start.minusSeconds(86400) },
            new Object[] { bob, 200, start.minusSeconds(86400) },
            new Object[] { alice, 350, start.plusSeconds(1) },
            new Object[] { bob, 100, start.plusSeconds(1) }
        )) {
            XpEvent event = new XpEvent();

            event.user = (AppUser) data[0];
            event.amount = (Integer) data[1];
            event.source = "lesson";
            event.createdAt = (java.time.Instant) data[2];
            em.persist(event);
        }

        em.flush();
        send("alice", get("/api/leaderboard?scope=all"), null)
            .andExpect(jsonPath("$.entries[0].isMe").value(true))
            .andExpect(jsonPath("$.entries[0].previousRank").value(2))
            .andExpect(jsonPath("$.entries[1].previousRank").value(1));
        send("bob", get("/api/me/stats"), null).andExpect(jsonPath("$.weeklyRank").value(2));
        send("alice", get("/api/leaderboard?scope=level"), null).andExpect(
            jsonPath("$.entries[0].previousRank").value(2)
        );
    }
}
