package com.signmate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.*;
import com.signmate.domain.AppUser;
import com.signmate.repository.UserRepository;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(
    properties = "spring.datasource.url=jdbc:h2:mem:committed-flows;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CommittedFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserRepository users;

    @Autowired
    jakarta.persistence.EntityManager em;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactionManager;

    @org.junit.jupiter.api.BeforeEach
    void publishTestCatalog() {
        new org.springframework.transaction.support.TransactionTemplate(
            transactionManager
        ).executeWithoutResult((status) ->
            em.createQuery("update Lesson l set l.published=true").executeUpdate()
        );
    }

    String correct(long lesson, int position) {
        return em
            .createQuery(
                "select q.correctOption from Question q where q.lesson.id=:lesson and q.position=:position",
                String.class
            )
            .setParameter("lesson", lesson)
            .setParameter("position", position)
            .getSingleResult();
    }

    JsonNode request(String user, MockHttpServletRequestBuilder r, Object body) throws Exception {
        if (body != null) {
            r.contentType("application/json").content(json.writeValueAsBytes(body));
        }

        var response = mvc
            .perform(r.with(jwt().jwt((j) -> j.subject(user).claim("name", user))))
            .andReturn()
            .getResponse();

        assertThat(response.getStatus())
            .withFailMessage(response.getContentAsString())
            .isEqualTo(200);

        return json.readTree(response.getContentAsString());
    }

    @Test
    void independentlyCommittedRequestsAndConcurrentFinishCannotDoubleAward() throws Exception {
        String user = "concurrent-learner";

        request(user, get("/api/me"), null);
        for (int i = 1; i <= 8; i++) {
            request(
                user,
                post("/api/lessons/check-answer"),
                Map.of(
                    "lessonId",
                    1,
                    "questionId",
                    i,
                    "selectedOptionId",
                    correct(1, i),
                    "userSessionId",
                    "s"
                )
            );
        }

        ExecutorService pool = Executors.newFixedThreadPool(4);

        try {
            List<Callable<JsonNode>> tasks = new ArrayList<>();

            for (int i = 0; i < 4; i++) {
                tasks.add(() ->
                    request(
                        user,
                        post("/api/lessons/finish"),
                        Map.of("lessonId", 1, "userSessionId", "s")
                    )
                );
            }

            for (Future<JsonNode> f : pool.invokeAll(tasks)) {
                assertThat(f.get(15, TimeUnit.SECONDS).get("score").asInt()).isEqualTo(100);
            }
        } finally {
            pool.shutdownNow();
        }

        AppUser stored = users.findByFirebaseUid(user).orElseThrow();

        assertThat(stored.xp).isEqualTo(130);
        assertThat(
            request(user, get("/api/learning-path"), null).get(0).get("done").asInt()
        ).isEqualTo(1);
        assertThat(request(user, get("/api/me/stats"), null).get("xpToday").asInt()).isEqualTo(130);
        request(user, get("/api/leaderboard"), null);
    }

    @Test
    void independentCallRequestsInitializeLazyRelationsAndPersistReview() throws Exception {
        String a = "committed-caller",
            b = "committed-callee";
        String bid = request(b, get("/api/me"), null).get("id").asText();
        String friendship = request(a, post("/api/friends/requests"), Map.of("userId", bid))
            .get("friendshipId")
            .asText();

        request(b, patch("/api/friends/requests/" + friendship), Map.of("action", "accept"));
        String call = request(a, post("/api/calls"), Map.of("partnerId", bid, "topic", "Gia đình"))
            .get("id")
            .asText();

        request(b, patch("/api/calls/" + call), Map.of("action", "accept"));
        request(a, post("/api/calls/" + call + "/messages"), Map.of("text", "Xin chào"));
        assertThat(
            request(b, get("/api/calls/" + call + "/messages"), null)
                .get(0)
                .get("text")
                .asText()
        ).isEqualTo("Xin chào");
        request(a, post("/api/calls/" + call + "/end"), null);
        request(b, post("/api/calls/" + call + "/reviews"), Map.of("rating", 5, "comment", "Tốt"));
        request(a, get("/api/calls"), null);
    }

    @Test
    void quizReviewSurvivesIndependentTransactions() throws Exception {
        String user = "committed-quiz";

        for (int lesson = 1; lesson <= 3; lesson++) {
            for (int question = 1; question <= 8; question++) {
                request(
                    user,
                    post("/api/lessons/check-answer"),
                    Map.of(
                        "lessonId",
                        lesson,
                        "questionId",
                        question,
                        "selectedOptionId",
                        correct(lesson, question),
                        "userSessionId",
                        "lesson-" + lesson
                    )
                );
            }

            request(
                user,
                post("/api/lessons/finish"),
                Map.of("lessonId", lesson, "userSessionId", "lesson-" + lesson)
            );
        }

        JsonNode quiz = request(user, get("/api/chapters/1/quiz"), null);
        Map<String, String> answers = new HashMap<>();

        quiz.get("questions").forEach((q) ->
            answers.put(
                q.get("id").asText(),
                em.find(com.signmate.domain.Question.class, q.get("id").asLong()).correctOption
            )
        );
        request(
            user,
            post("/api/chapters/1/quiz/submit"),
            Map.of("userSessionId", "quiz", "answers", answers)
        );
        JsonNode result = request(user, get("/api/chapters/1/quiz/result"), null);

        assertThat(result.get("review").size()).isEqualTo(24);
        assertThat(result.get("review").get(0).get("correct").asBoolean()).isTrue();
        assertThat(result.get("score").asInt()).isEqualTo(100);
        assertThat(users.findByFirebaseUid(user).orElseThrow().xp).isEqualTo(490);
    }
}
