package com.signmate.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.api.*;
import com.signmate.domain.*;
import com.signmate.repository.LessonRepository;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LearningService {

    private final OrmStore db;
    private final UserService users;
    private final LessonRepository lessons;
    private final ObjectMapper json;
    private final XpPolicy xpPolicy;
    private final HeartsPolicy heartsPolicy;

    @org.springframework.beans.factory.annotation.Value("${app.quiz.max-submissions-per-hour:10}")
    private int maxQuizSubmissionsPerHour;

    public LearningService(
        OrmStore db,
        UserService users,
        LessonRepository lessons,
        ObjectMapper json,
        XpPolicy xpPolicy,
        HeartsPolicy heartsPolicy
    ) {
        this.db = db;
        this.users = users;
        this.lessons = lessons;
        this.json = json;
        this.xpPolicy = xpPolicy;
        this.heartsPolicy = heartsPolicy;
    }

    static int percentage(long correct, int total) {
        return total == 0 ? 0 : (int) Math.round((correct * 100.0) / total);
    }

    private List<Question> questions(Lesson lesson) {
        return db.list(
            Question.class,
            "select q from Question q where q.lesson=:lesson order by q.position",
            Map.of("lesson", lesson),
            100
        );
    }

    private LessonProgress progress(AppUser user, Lesson lesson) {
        return db
            .one(
                LessonProgress.class,
                "select p from LessonProgress p where p.user=:user and p.lesson=:lesson",
                Map.of("user", user, "lesson", lesson)
            )
            .orElse(null);
    }

    private boolean completed(AppUser user, Lesson lesson) {
        LessonProgress p = progress(user, lesson);

        return p != null && p.completed;
    }

    private void requireUnlocked(AppUser user, Lesson lesson) {
        if (!lesson.published) {
            throw ApiException.forbidden("LESSON_UNPUBLISHED", "Lesson videos are being updated");
        }

        requireSequenceUnlocked(user, lesson);
    }

    private void requireSequenceUnlocked(AppUser user, Lesson lesson) {
        Lesson previous = previousLesson(lesson);
        Chapter previousChapter = db
            .one(
                Chapter.class,
                "select c from Chapter c where c.id<:id order by c.id desc",
                Map.of("id", lesson.getChapter().id)
            )
            .orElse(null);

        if (
            previousChapter != null &&
            db
                .one(
                    Integer.class,
                    "select max(q.score) from QuizAttempt q where q.user=:u and q.chapter=:c",
                    Map.of("u", user, "c", previousChapter)
                )
                .orElse(0) < 70
        ) {
            throw ApiException.forbidden(
                "LESSON_LOCKED",
                "Pass the previous chapter quiz with at least 70 percent"
            );
        }

        if (
            previous != null &&
            Objects.equals(previous.getChapter().id, lesson.getChapter().id) &&
            !completed(user, previous)
        ) {
            throw ApiException.forbidden("LESSON_LOCKED", "Complete the previous lesson first");
        }
    }

    private Lesson previousLesson(Lesson lesson) {
        return db
            .one(
                Lesson.class,
                "select l from Lesson l join fetch l.chapter where l.published=true and (l.chapter.id<:chapter or (l.chapter.id=:chapter and l.position<:position)) order by l.chapter.id desc,l.position desc",
                Map.of("chapter", lesson.getChapter().id, "position", lesson.position)
            )
            .orElse(null);
    }

    public List<Map<String, Object>> learningPath() {
        AppUser user = users.current();
        List<Chapter> chapters = db.list(
            Chapter.class,
            "select c from Chapter c order by c.id",
            Map.of(),
            100
        );
        List<Lesson> allLessons = db.list(
            Lesson.class,
            "select l from Lesson l join fetch l.chapter order by l.chapter.id,l.position",
            Map.of(),
            Integer.MAX_VALUE
        );
        Set<Long> doneIds = new HashSet<>();

        Set<Long> theoryIds = new HashSet<>();
        db.list(
            Object[].class,
            "select p.lesson.id,p.completed,p.theoryCompletedAt from LessonProgress p where p.user=:u",
            Map.of("u", user),
            Integer.MAX_VALUE
        ).forEach((row) -> {
            if (Boolean.TRUE.equals(row[1])) doneIds.add((Long) row[0]);
            if (row[2] != null) theoryIds.add((Long) row[0]);
        });
        Map<Long, Integer> scores = new HashMap<>();

        db.list(
            Object[].class,
            "select q.chapter.id,max(q.score) from QuizAttempt q where q.user=:u group by q.chapter.id",
            Map.of("u", user),
            Integer.MAX_VALUE
        ).forEach((row) -> scores.put((Long) row[0], (Integer) row[1]));

        return chapters
            .stream()
            .map((c) -> {
                List<Lesson> list = allLessons
                    .stream()
                    .filter((l) -> Objects.equals(l.getChapter().id, c.id))
                    .toList();
                long done = list
                    .stream()
                    .filter((l) -> doneIds.contains(l.id))
                    .count();
                int chapterIndex = chapters.indexOf(c);
                boolean chapterOpen =
                    chapterIndex == 0 ||
                    scores.getOrDefault(chapters.get(chapterIndex - 1).id, 0) >= 70;
                List<Map<String, Object>> cards = list
                    .stream()
                    .map((l) -> {
                        int index = list.indexOf(l);
                        boolean unlocked =
                            chapterOpen &&
                            list
                                .stream()
                                .filter(
                                    (previous) ->
                                        previous.published && previous.position < l.position
                                )
                                .allMatch((previous) -> doneIds.contains(previous.id));

                        return Map.<String, Object>of(
                            "id",
                            l.id,
                            "title",
                            l.title,
                            "icon",
                            l.icon,
                            "x",
                            l.x,
                            "y",
                            l.y,
                            "theoryUnlocked",
                            unlocked,
                            "theoryCompleted",
                            theoryIds.contains(l.id),
                            "published",
                            l.published,
                            "unavailableReason",
                            l.published ? "" : "Video đang được cập nhật",
                            "status",
                            !l.published
                                ? "locked"
                                : doneIds.contains(l.id)
                                  ? "completed"
                                  : unlocked
                                    ? "active"
                                    : "locked"
                        );
                    })
                    .toList();
                int quizScore = scores.getOrDefault(c.id, 0);

                return Map.<String, Object>of(
                    "id",
                    c.id,
                    "tag",
                    "Chương " + c.id,
                    "title",
                    c.title,
                    "desc",
                    c.description,
                    "done",
                    done,
                    "total",
                    list.size(),
                    "status",
                    !list.isEmpty() && done == list.size()
                        ? "completed"
                        : cards
                                .stream()
                                .anyMatch(
                                    (l) ->
                                        "active".equals(l.get("status")) ||
                                        (Boolean.TRUE.equals(l.get("theoryUnlocked")) &&
                                            !Boolean.TRUE.equals(l.get("theoryCompleted")))
                                )
                          ? "active"
                          : "locked",
                    "header",
                    Map.of("x", c.headerX, "y", c.headerY),
                    "lessons",
                    cards,
                    "quiz",
                    Map.of(
                        "x",
                        c.quizX,
                        "y",
                        c.quizY,
                        "status",
                        list.stream().noneMatch((l) -> l.published)
                            ? "locked"
                            : quizScore >= 70
                              ? "completed"
                              : chapterOpen &&
                                  list
                                      .stream()
                                      .filter((l) -> l.published)
                                      .allMatch((l) -> doneIds.contains(l.id))
                                ? "unlocked"
                                : "locked",
                        "score",
                        quizScore
                    )
                );
            })
            .toList();
    }

    public Map<String, Object> theory(long id) {
        AppUser user = users.current();
        Lesson lesson = db.get(Lesson.class, id);
        requireSequenceUnlocked(user, lesson);
        LessonProgress saved = progress(user, lesson);
        return Map.of(
            "id",
            lesson.id,
            "title",
            lesson.title,
            "chapterId",
            lesson.getChapter().id,
            "published",
            lesson.published,
            "theoryCompleted",
            saved != null && saved.theoryCompletedAt != null
        );
    }

    public Map<String, Object> completeTheory(long id) {
        AppUser user = users.currentForUpdate();
        Lesson lesson = db.get(Lesson.class, id);
        requireSequenceUnlocked(user, lesson);
        LessonProgress saved = progress(user, lesson);
        if (saved == null) {
            saved = new LessonProgress();
            saved.user = user;
            saved.lesson = lesson;
            db.save(saved);
        }
        // Self-reported reading completion grants no XP and cannot pass an assessment.
        saved.theoryCompletedAt = Instant.now();
        users.touchActive(user);
        return Map.of("id", id, "theoryCompleted", true, "completedAt", saved.theoryCompletedAt);
    }

    public Map<String, Object> lesson(long id) {
        AppUser user = users.currentForUpdate();
        heartsPolicy.refresh(user, Instant.now());
        Lesson l = lessons.findById(id).orElseThrow(() -> ApiException.missing("Lesson"));

        requireUnlocked(user, l);

        return nullableMap(
            "id",
            l.id,
            "title",
            l.title,
            "chapterId",
            l.getChapter().id,
            "maxHearts",
            heartsPolicy.max,
            "hearts",
            heartsPolicy.balance(user, Instant.now()),
            "nextHeartAt",
            heartsPolicy.next(user),
            "questions",
            questions(l)
                .stream()
                .map((q) -> question(q, false))
                .toList()
        );
    }

    private Map<String, Object> nullableMap(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) result.put((String) values[i], values[i + 1]);
        return result;
    }

    private Map<String, Object> question(Question q, boolean quiz) {
        try {
            return Map.of(
                "id",
                quiz ? q.id : q.position,
                "prompt",
                q.prompt,
                "videoUrl",
                q.videoUrl,
                "options",
                json.readValue(q.optionsJson, new TypeReference<List<Map<String, Object>>>() {})
            );
        } catch (Exception e) {
            throw new IllegalStateException("Invalid question seed data", e);
        }
    }

    private LessonAttempt attempt(AppUser user, Lesson lesson, String key, boolean create) {
        Optional<LessonAttempt> found = db.one(
            LessonAttempt.class,
            "select a from LessonAttempt a where a.user=:u and a.lesson=:l and a.sessionKey=:key",
            Map.of("u", user, "l", lesson, "key", key)
        );

        if (found.isPresent()) {
            LessonAttempt saved = found.get();

            if (
                (create || saved.finishedAt == null) &&
                saved.contentVersion != lesson.contentVersion
            ) {
                throw ApiException.conflict(
                    "CONTENT_UPDATED",
                    "Lesson content changed; start a new attempt"
                );
            }

            return saved;
        }

        if (!create) {
            throw ApiException.missing("Lesson attempt");
        }

        heartsPolicy.require(user);
        LessonAttempt a = new LessonAttempt();

        a.user = user;
        a.lesson = lesson;
        a.sessionKey = key;
        a.contentVersion = lesson.contentVersion;
        a.hearts = user.hearts;

        return db.save(a);
    }

    public Map<String, Object> check(Requests.CheckAnswer request) {
        AppUser user = users.currentForUpdate();
        Lesson lesson = db.get(Lesson.class, request.lessonId());

        requireUnlocked(user, lesson);
        Question q = db
            .one(
                Question.class,
                "select q from Question q where q.lesson=:l and q.position=:position",
                Map.of("l", lesson, "position", request.questionId().intValue())
            )
            .orElseThrow(() -> ApiException.missing("Question"));
        LessonAttempt a = attempt(user, lesson, request.userSessionId(), true);
        Answer previous = db
            .one(
                Answer.class,
                "select r from Answer r where r.attempt=:a and r.question=:q",
                Map.of("a", a, "q", q)
            )
            .orElse(null);

        if (previous != null) {
            if (!previous.selectedOption.equals(request.selectedOptionId())) {
                throw ApiException.conflict(
                    "ALREADY_ANSWERED",
                    "Question already answered; start a new session to retry"
                );
            }

            return answerResponse(previous, a);
        }

        if (a.finishedAt != null || a.hearts <= 0) {
            throw ApiException.conflict("ATTEMPT_CLOSED", "Attempt is closed");
        }

        heartsPolicy.require(user);
        Answer answer = new Answer();

        answer.attempt = a;
        answer.question = q;
        answer.selectedOption = request.selectedOptionId();
        answer.correct = q.correctOption.equals(request.selectedOptionId());
        db.save(answer);
        a.correctStreak = answer.correct ? a.correctStreak + 1 : 0;
        boolean signsEvent = a.correctStreak >= 5 && !a.signsRecorded;

        if (signsEvent) {
            a.signsRecorded = true;
            // A quest event records verified activity, not an additional XP reward.
            XpEvent event = new XpEvent();

            event.user = user;
            event.source = "signs";
            event.amount = 0;
            db.save(event);
        }

        if (!answer.correct) {
            heartsPolicy.spend(user);
        }

        a.hearts = user.hearts;
        Map<String, Object> response = answerResponse(answer, a);

        if (signsEvent) {
            response.put("eventType", "signs");
        }

        return response;
    }

    private Map<String, Object> answerResponse(Answer r, LessonAttempt a) {
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("correct", r.correct);
        result.put("explanation", r.getQuestion().explanation);
        result.put("correctStreak", a.correctStreak);
        result.put("correctOptionId", r.getQuestion().correctOption);
        result.put("aiAccuracy", null);
        result.put("xpEarned", 0);
        result.put("pendingXp", r.correct ? xpPolicy.perCorrect : 0);
        result.put("hearts", a.hearts);
        result.put(
            "nextHeartAt",
            a.getUser().hearts < heartsPolicy.max ? heartsPolicy.next(a.getUser()) : null
        );
        int correct = (int) db.count(
            "select count(r) from Answer r where r.attempt=:a and r.correct=true",
            Map.of("a", a)
        );
        LessonProgress saved = progress(a.getUser(), a.getLesson());

        result.put(
            "pendingXp",
            r.correct
                ? saved != null && saved.xpAwarded
                    ? xpPolicy.replay(1, replayEarnedToday(a.getUser()))
                    : xpPolicy.perCorrect
                : 0
        );
        int preview =
            saved != null && saved.xpAwarded
                ? xpPolicy.replay(correct, replayEarnedToday(a.getUser()))
                : percentage(correct, questions(a.getLesson()).size()) >= 70
                  ? xpPolicy.lessonFirstPass + correct * xpPolicy.perCorrect
                  : 0;

        result.put("xpPreview", preview);

        return result;
    }

    private long replayEarnedToday(AppUser user) {
        Instant today = LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant();

        return db
            .one(
                Long.class,
                "select sum(a.awardedXp) from LessonAttempt a where a.user=:u and a.finishedAt>=:today and a.xpReason in ('REPLAY','CAPPED')",
                Map.of("u", user, "today", today)
            )
            .orElse(0L);
    }

    public Map<String, Object> finish(Requests.FinishLesson request) {
        AppUser user = users.currentForUpdate();
        Lesson lesson = db.get(Lesson.class, request.lessonId());
        LessonAttempt a = attempt(user, lesson, request.userSessionId(), false);

        if (a.finishedAt == null) {
            List<Answer> answers = db.list(
                Answer.class,
                "select r from Answer r where r.attempt=:a",
                Map.of("a", a),
                100
            );
            int total = questions(lesson).size();

            if (answers.size() != total && a.hearts > 0) {
                throw ApiException.conflict(
                    "ATTEMPT_INCOMPLETE",
                    "Answer all questions before finishing"
                );
            }

            long correct = answers
                .stream()
                .filter((r) -> r.correct)
                .count();

            a.score = percentage(correct, total);
            a.finishedAt = Instant.now();
            LessonProgress p = progress(user, lesson);

            if (p == null) {
                p = new LessonProgress();
                p.user = user;
                p.lesson = lesson;
                db.save(p);
            }

            p.bestScore = Math.max(p.bestScore, a.score);

            if (p.xpAwarded) {
                a.awardedXp = xpPolicy.replay((int) correct, replayEarnedToday(user));
                a.xpReason =
                    a.awardedXp < (int) correct * xpPolicy.replayPerCorrect ? "CAPPED" : "REPLAY";
            } else if (a.score >= 70) {
                a.awardedXp = (int) correct * xpPolicy.perCorrect + xpPolicy.lessonFirstPass;
                p.xpAwarded = true;
                a.xpReason = "FIRST";
            } else {
                a.xpReason = "NOT_PASSED";
            }

            if (a.score >= 70) {
                p.completed = true;
            }

            users.award(user, a.awardedXp, "lesson");
            users.touchActive(user);
        }

        return summary(a);
    }

    private Map<String, Object> summary(LessonAttempt a) {
        long seconds = Math.max(0, Duration.between(a.startedAt, a.finishedAt).getSeconds());
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("attemptId", a.id);
        result.put(
            "label",
            "BÀI HỌC " + a.getLesson().id + " · CHƯƠNG " + a.getLesson().getChapter().id
        );
        result.put("title", a.getLesson().title);
        result.put("score", a.score);
        result.put("passed", a.score >= 70);
        result.put("xp", a.awardedXp);
        result.put("level", 1 + a.getUser().xp / 1000);
        result.put("xpReason", a.xpReason);
        LessonProgress saved = progress(a.getUser(), a.getLesson());

        result.put("xpPreviouslyAwarded", a.awardedXp == 0 && saved != null && saved.xpAwarded);
        result.put("durationSeconds", seconds);
        result.put("time", String.format("%02d:%02d", seconds / 60, seconds % 60));
        result.put("timeUnit", "phút");
        result.put("timeNote", "");
        result.put(
            "nextLesson",
            lessons
                .findById(a.getLesson().id + 1)
                .map((l) -> l.title)
                .orElse("Đã hoàn thành lộ trình")
        );
        result.put("breakdown", List.of(Map.of("label", a.getLesson().title, "pct", a.score)));

        return result;
    }

    private List<Question> quizQuestions(AppUser user, Chapter chapter) {
        List<Lesson> list = db.list(
            Lesson.class,
            "select l from Lesson l where l.chapter=:c and l.published=true",
            Map.of("c", chapter),
            100
        );

        if (list.isEmpty() || !list.stream().allMatch((l) -> l.published && completed(user, l))) {
            throw ApiException.forbidden(
                "QUIZ_LOCKED",
                "Complete every lesson in this chapter to unlock the quiz"
            );
        }

        return db.list(
            Question.class,
            "select q from Question q where q.lesson.chapter=:c and q.lesson.published=true order by q.lesson.position,q.position",
            Map.of("c", chapter),
            100
        );
    }

    @org.springframework.beans.factory.annotation.Value("${app.quiz.duration-seconds:600}")
    private int quizDurationSeconds;

    public Map<String, Object> quiz(long id) {
        AppUser user = users.currentForUpdate();
        Chapter c = db.get(Chapter.class, id);
        List<Question> questions = quizQuestions(user, c);
        QuizSession session = db
            .one(
                QuizSession.class,
                "select s from QuizSession s where s.user=:u and s.chapter=:c",
                Map.of("u", user, "c", c)
            )
            .orElse(null);
        if (session == null) {
            session = new QuizSession();
            session.user = user;
            session.chapter = c;
            session.startedAt = Instant.now();
            session.deadline = session.startedAt.plusSeconds(quizDurationSeconds);
            db.save(session);
        }
        return Map.of(
            "chapterId",
            id,
            "title",
            c.title,
            "durationSeconds",
            quizDurationSeconds,
            "startedAt",
            session.startedAt,
            "deadline",
            session.deadline,
            "questions",
            questions
                .stream()
                .map((q) -> question(q, true))
                .toList()
        );
    }

    public Map<String, Object> submitQuiz(long id, Requests.QuizSubmission request) {
        AppUser user = users.currentForUpdate();
        Chapter c = db.get(Chapter.class, id);
        QuizAttempt old = db
            .one(
                QuizAttempt.class,
                "select a from QuizAttempt a where a.user=:u and a.chapter=:c and a.sessionKey=:key",
                Map.of("u", user, "c", c, "key", request.userSessionId())
            )
            .orElse(null);

        if (old != null) {
            return quizResult(old);
        }

        if (
            db.count(
                "select count(a) from QuizAttempt a where a.user=:u and a.createdAt>=:start",
                Map.of("u", user, "start", Instant.now().minusSeconds(3600))
            ) >= maxQuizSubmissionsPerHour
        ) {
            throw new ApiException(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                "QUIZ_RATE_LIMIT",
                "Too many quiz submissions; try again later"
            );
        }

        QuizSession session = db
            .one(
                QuizSession.class,
                "select s from QuizSession s where s.user=:u and s.chapter=:c",
                Map.of("u", user, "c", c)
            )
            .orElse(null);
        if (session == null) throw ApiException.conflict(
            "ATTEMPT_CLOSED",
            "Open the quiz before submitting"
        );
        boolean expired = Instant.now().isAfter(session.deadline);
        List<Question> list = quizQuestions(user, c);
        Set<Long> ids = new HashSet<>(
            list
                .stream()
                .map((q) -> q.id)
                .toList()
        );

        if (!ids.containsAll(request.answers().keySet())) {
            throw ApiException.badRequest("Submit only questions supplied by this chapter quiz");
        }

        QuizAttempt a = new QuizAttempt();

        a.user = user;
        a.chapter = c;
        a.sessionKey = request.userSessionId();
        a.totalQuestions = list.size();
        a.correctCount = (int) list
            .stream()
            .filter((q) -> q.correctOption.equals(request.answers().get(q.id)))
            .count();
        a.score = expired ? 0 : percentage(a.correctCount, a.totalQuestions);

        try {
            a.reviewJson = json.writeValueAsString(
                list
                    .stream()
                    .map((q) ->
                        Map.of(
                            "id",
                            q.id,
                            "title",
                            q.title,
                            "correct",
                            q.correctOption.equals(request.answers().get(q.id)),
                            "selectedOptionId",
                            request.answers().getOrDefault(q.id, ""),
                            "correctOptionId",
                            q.correctOption,
                            "question",
                            question(q, true)
                        )
                    )
                    .toList()
            );
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize quiz review", e);
        }

        boolean awarded =
            db.count(
                "select count(a) from QuizAttempt a where a.user=:u and a.chapter=:c and a.awardedXp>0",
                Map.of("u", user, "c", c)
            ) > 0;

        a.awardedXp = a.score >= 70 && !awarded ? xpPolicy.quizFirstPass : 0;
        users.award(user, a.awardedXp, "quiz");
        users.touchActive(user);
        db.save(a);
        db.remove(session);

        return quizResult(a);
    }

    public Map<String, Object> latestQuiz(long id) {
        AppUser user = users.current();
        QuizAttempt a = db
            .one(
                QuizAttempt.class,
                "select a from QuizAttempt a where a.user=:u and a.chapter.id=:id order by a.createdAt desc",
                Map.of("u", user, "id", id)
            )
            .orElseThrow(() -> ApiException.missing("Quiz result"));

        return quizResult(a);
    }

    private Map<String, Object> quizResult(QuizAttempt a) {
        try {
            List<Map<String, Object>> review = json.readValue(
                a.reviewJson,
                new TypeReference<List<Map<String, Object>>>() {}
            );
            List<?> snapshot = review
                .stream()
                .map((row) -> row.get("question"))
                .filter(Objects::nonNull)
                .toList();

            return Map.of(
                "id",
                a.id,
                "chapterId",
                a.getChapter().id,
                "score",
                a.score,
                "passed",
                a.score >= 70,
                "correctCount",
                a.correctCount,
                "totalQuestions",
                a.totalQuestions,
                "xp",
                a.awardedXp,
                "createdAt",
                a.createdAt,
                "review",
                review,
                "questions",
                snapshot.size() == review.size()
                    ? snapshot
                    : db
                          .list(
                              Question.class,
                              "select q from Question q where q.lesson.chapter=:c and q.lesson.published=true order by q.lesson.position,q.position",
                              Map.of("c", a.getChapter()),
                              100
                          )
                          .stream()
                          .map((q) -> question(q, true))
                          .toList()
            );
        } catch (Exception e) {
            throw new IllegalStateException("Cannot read quiz review", e);
        }
    }
}
