package com.signmate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.signmate.domain.*;
import com.signmate.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = "spring.datasource.url=jdbc:h2:mem:content-contract;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ContentContractTest {

    @Autowired
    EntityManager em;

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Test
    void correctPositionsAreBalancedAndFirstLessonUsesApprovedLabels() {
        List<Question> questions = em
            .createQuery("select q from Question q order by q.id", Question.class)
            .getResultList();

        for (String key : List.of("A", "B", "C", "D")) {
            assertThat(
                questions
                    .stream()
                    .filter((q) -> key.equals(q.correctOption))
                    .count()
            ).isLessThanOrEqualTo((long) (questions.size() * .4));
        }

        assertThat(
            questions
                .stream()
                .limit(8)
                .map((q) -> q.title)
        ).containsExactly("Chữ A", "Chữ B", "Chữ C", "Chữ D", "Số 0", "Số 1", "Số 2", "Số 3");
        assertThat(
            questions
                .stream()
                .limit(8)
                .map((q) -> q.videoUrl)
        ).allMatch((url) -> url.startsWith("/videos/vsl/D"));
    }

    @Test
    void questionResponseHidesAnswerLabelsAndUnpublishedLessonsStayLocked() throws Exception {
        em.find(Lesson.class, 2L).published = false;
        var user = jwt().jwt((j) -> j.subject("content-contract"));

        mvc.perform(get("/api/lessons/1").with(user))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions[0].prompt").exists())
            .andExpect(jsonPath("$.questions[0].title").doesNotExist())
            .andExpect(jsonPath("$.questions[0].target").doesNotExist())
            .andExpect(jsonPath("$.questions[0].thumbLabel").doesNotExist())
            .andExpect(jsonPath("$.questions[0].contentStatus").doesNotExist())
            .andExpect(jsonPath("$.questions[0].correctOption").doesNotExist());
        mvc.perform(get("/api/lessons/2").with(user))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("LESSON_UNPUBLISHED"));
        mvc.perform(get("/api/learning-path").with(user))
            .andExpect(jsonPath("$[0].lessons[1].published").value(false))
            .andExpect(jsonPath("$[0].lessons[1].status").value("locked"));
        LessonAttempt old = new LessonAttempt();

        old.user = users.findByFirebaseUid("content-contract").orElseThrow();
        old.lesson = em.find(Lesson.class, 1L);
        old.sessionKey = "old";
        old.contentVersion = 1;
        em.persist(old);
        em.flush();
        mvc.perform(
            post("/api/lessons/check-answer")
                .with(user)
                .contentType("application/json")
                .content(
                    "{\"lessonId\":1,\"questionId\":1,\"selectedOptionId\":\"A\",\"userSessionId\":\"old\"}"
                )
        )
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONTENT_UPDATED"));
    }
}
