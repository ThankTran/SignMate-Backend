package com.signmate.api;

import com.signmate.service.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class LearningController {

    private final LearningService learning;

    public LearningController(LearningService learning) {
        this.learning = learning;
    }

    @GetMapping("/learning-path")
    public List<Map<String, Object>> path() {
        return learning.learningPath();
    }

    @GetMapping("/lessons/{id}")
    public Map<String, Object> lesson(@PathVariable long id) {
        return learning.lesson(id);
    }

    @GetMapping("/lessons/{id}/theory")
    public Map<String, Object> theory(@PathVariable long id) {
        return learning.theory(id);
    }

    @PostMapping("/lessons/{id}/theory/complete")
    public Map<String, Object> completeTheory(@PathVariable long id) {
        return learning.completeTheory(id);
    }

    @PostMapping("/lessons/check-answer")
    public Map<String, Object> check(@Valid @RequestBody Requests.CheckAnswer r) {
        return learning.check(r);
    }

    @PostMapping("/lessons/finish")
    public Map<String, Object> finish(@Valid @RequestBody Requests.FinishLesson r) {
        return learning.finish(r);
    }

    @GetMapping("/chapters/{id}/quiz")
    public Map<String, Object> quiz(@PathVariable long id) {
        return learning.quiz(id);
    }

    @PostMapping("/chapters/{id}/quiz/submit")
    public Map<String, Object> submit(
        @PathVariable long id,
        @Valid @RequestBody Requests.QuizSubmission r
    ) {
        return learning.submitQuiz(id, r);
    }

    @GetMapping("/chapters/{id}/quiz/result")
    public Map<String, Object> result(@PathVariable long id) {
        return learning.latestQuiz(id);
    }
}
