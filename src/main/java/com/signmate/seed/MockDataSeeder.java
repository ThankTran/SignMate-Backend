package com.signmate.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.domain.*;
import jakarta.persistence.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.hibernate.Hibernate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Explicit local-only fixtures. Never invoked by a normal application startup. */
@Service
@Profile("(local | dev | staging | test) & !prod")
public class MockDataSeeder {

    @PersistenceContext
    private EntityManager em;

    @org.springframework.beans.factory.annotation.Value("${app.zone}")
    private String zone;

    private final ObjectMapper json;
    private static final Instant BASE = Instant.now()
        .minusSeconds(86400)
        .truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    private static final String[] NAMES = {
        "Nguyễn Minh Anh",
        "Trần Quốc Bảo",
        "Lê Ngọc Hà",
        "Phạm Gia Hân",
        "Hoàng Minh Khang",
        "Vũ Lan Chi",
        "Đặng Đức Nam",
        "Bùi Thảo Vy",
        "Đỗ Tuấn Kiệt",
        "Ngô Mai Linh"
    };
    private static final String[] TITLES = {
        "Trường học",
        "Công việc",
        "Du lịch",
        "Ăn uống",
        "Mua sắm",
        "Thời tiết",
        "Sức khỏe",
        "Văn hóa"
    };
    private static final String[] TOPICS = {
        "Gia đình",
        "Công việc",
        "Du lịch",
        "Sở thích cá nhân",
        "Văn hóa & Nghệ thuật",
        "Công nghệ",
        "Giáo dục"
    };

    public MockDataSeeder(ObjectMapper json) {
        this.json = json;
    }

    private <T> T get(Class<T> type, Object id) {
        Object value = em.find(type, id);

        return value == null ? null : type.cast(Hibernate.unproxy(value));
    }

    private <T> T ensure(
        Class<T> type,
        String where,
        Map<String, Object> parameters,
        Supplier<T> make
    ) {
        var query = em.createQuery(
            "select e from " + type.getSimpleName() + " e where " + where,
            type
        );

        parameters.forEach(query::setParameter);
        T existing = query.setMaxResults(1).getResultStream().findFirst().orElse(null);

        if (existing != null) {
            return type.cast(Hibernate.unproxy(existing));
        }

        T entity = make.get();

        em.persist(entity);

        return entity;
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Question> questions(Lesson lesson) {
        return em
            .createQuery(
                "select q from Question q where q.lesson=:l order by q.position",
                Question.class
            )
            .setParameter("l", lesson)
            .getResultList();
    }

    @Transactional
    public Map<String, Long> seed() {
        em.find(MatchLock.class, 1L, LockModeType.PESSIMISTIC_WRITE);
        catalog();
        List<AppUser> people = new ArrayList<>();

        for (int n = 1; n <= 10; n++) {
            final int i = n;
            AppUser u = ensure(
                AppUser.class,
                "e.firebaseUid=:uid",
                Map.of("uid", "mock-signmate-" + i),
                () -> {
                    AppUser user = new AppUser();

                    user.firebaseUid = "mock-signmate-" + i;
                    user.name = NAMES[i - 1];
                    user.email = "learner" + i + "@example.invalid";
                    user.bio = "[MOCK] Học ngôn ngữ ký hiệu mỗi ngày.";
                    user.userType = i % 3 == 0 ? "deaf" : "hearing";
                    user.createdAt = BASE.minusSeconds(86400);
                    user.lastActiveDate = LocalDate.now(java.time.ZoneId.of(zone));
                    user.streak = 1;
                    user.bestStreak = 1;
                    // Existing sample curriculum has 8 questions per lesson.
                    user.xp = 0;
                    for (long lesson = 1; lesson <= 3; lesson++) {
                        user.xp += questions(get(Lesson.class, lesson)).size() * 10 + 50;
                    }

                    user.xp += 100;

                    return user;
                }
            );

            people.add(u);
            learning(u, i);
            ensure(
                Notification.class,
                "e.user=:u and e.type='mock-welcome'",
                Map.of("u", u),
                () -> {
                    Notification v = new Notification();

                    v.user = u;
                    v.type = "mock-welcome";
                    v.message = "[MOCK] Chào " + u.name + ", hãy tiếp tục lộ trình học!";
                    v.createdAt = BASE.plusSeconds(i);

                    if (i % 2 == 0) {
                        v.readAt = BASE.plusSeconds(100);
                    }

                    return v;
                }
            );
            ensure(
                PracticeSession.class,
                "e.user=:u and e.sessionKey='mock-v1-practice'",
                Map.of("u", u),
                () -> {
                    PracticeSession p = new PracticeSession();

                    p.user = u;
                    p.sessionKey = "mock-v1-practice";
                    p.sign = "Xin chào";
                    p.startedAt = BASE.plusSeconds(7200 + i * 60);
                    p.finishedAt = p.startedAt.plusSeconds(180);

                    return p;
                }
            );
        }

        for (int n = 0; n < 10; n++) {
            final int i = n;
            AppUser a = people.get(i),
                b = people.get((i + 1) % 10);
            String pair =
                a.id.toString().compareTo(b.id.toString()) < 0
                    ? a.id + ":" + b.id
                    : b.id + ":" + a.id;

            ensure(Friendship.class, "e.pairKey=:pair", Map.of("pair", pair), () -> {
                Friendship f = new Friendship();

                f.sender = a;
                f.recipient = b;
                f.pairKey = pair;
                f.status = i % 3 == 0 ? "pending" : "accepted";
                f.createdAt = BASE.minusSeconds(3600);

                return f;
            });
            Instant stamp = BASE.plusSeconds(10800 + i * 1800);
            CallSession call = ensure(
                CallSession.class,
                "e.caller=:u and e.callee=:v and e.status='ended'",
                Map.of("u", a, "v", b),
                () -> {
                    CallSession c = new CallSession();

                    c.caller = a;
                    c.callee = b;
                    c.topic = TOPICS[i % TOPICS.length];
                    c.status = "ended";
                    c.createdAt = stamp;
                    c.startedAt = stamp.plusSeconds(30);
                    c.endedAt = stamp.plusSeconds(630);

                    return c;
                }
            );

            for (AppUser participant : List.of(a, b)) {
                ensure(
                    CallReview.class,
                    "e.call=:c and e.user=:u",
                    Map.of("c", call, "u", participant),
                    () -> {
                        CallReview r = new CallReview();

                        r.call = call;
                        r.user = participant;
                        r.rating = 3 + (i % 3);
                        r.comment = "[MOCK] Buổi luyện tập hữu ích, cần thực hành thêm.";

                        return r;
                    }
                );
                ensure(
                    ChatMessage.class,
                    "e.call=:c and e.user=:u and e.text=:text",
                    Map.of(
                        "c",
                        call,
                        "u",
                        participant,
                        "text",
                        "[MOCK] Xin chào, cùng luyện tập nhé!"
                    ),
                    () -> {
                        ChatMessage m = new ChatMessage();

                        m.call = call;
                        m.user = participant;
                        m.text = "[MOCK] Xin chào, cùng luyện tập nhé!";
                        m.createdAt = call.startedAt.plusSeconds(10);

                        return m;
                    }
                );
                String kind = participant == a ? "offer" : "answer";

                ensure(
                    CallSignal.class,
                    "e.call=:c and e.user=:u and e.type=:type",
                    Map.of("c", call, "u", participant, "type", kind),
                    () -> {
                        CallSignal s = new CallSignal();

                        s.call = call;
                        s.user = participant;
                        s.type = kind;
                        s.payload = encode(Map.of("mock", true, "type", kind, "sdp", ""));
                        s.createdAt = call.startedAt;

                        return s;
                    }
                );
            }

            ensure(
                CallReport.class,
                "e.call=:c and e.user=:u and e.reason=:reason",
                Map.of(
                    "c",
                    call,
                    "u",
                    a,
                    "reason",
                    "[MOCK] Âm thanh gián đoạn; dữ liệu minh họa, không phải báo cáo thật."
                ),
                () -> {
                    CallReport r = new CallReport();

                    r.call = call;
                    r.user = a;
                    r.reportedUser = b;
                    r.reason =
                        "[MOCK] Âm thanh gián đoạn; dữ liệu minh họa, không phải báo cáo thật.";
                    r.createdAt = call.endedAt.plusSeconds(60);

                    return r;
                }
            );
            ensure(MatchTicket.class, "e.user=:u", Map.of("u", a), () -> {
                MatchTicket t = new MatchTicket();

                t.user = a;
                t.topic = call.topic;
                t.call = call;
                t.expiresAt = stamp.minusSeconds(1);

                return t;
            });
        }

        // Only row 1 is used by the application. Spare rows satisfy the requested
        // 10-row fixture minimum without changing the singleton locking protocol.
        for (long id = 2; id <= 10; id++) {
            if (get(MatchLock.class, id) == null) {
                MatchLock lock = new MatchLock();

                lock.id = id;
                em.persist(lock);
            }
        }

        em.flush();

        return counts();
    }

    private void catalog() {
        for (long chapterId = 3; chapterId <= 10; chapterId++) {
            Chapter c = get(Chapter.class, chapterId);

            if (c == null) {
                c = new Chapter();
                c.id = chapterId;
                c.title = TITLES[(int) chapterId - 3];
                c.description = "[MOCK] Từ vựng và hội thoại theo chủ đề " + c.title + ".";
                c.headerX = 50;
                c.headerY = 6.06;
                c.quizX = 80;
                c.quizY = 84.85;
                em.persist(c);
            }

            for (int position = 1; position <= 3; position++) {
                long lessonId = (chapterId - 1) * 3 + position;
                Lesson lesson = get(Lesson.class, lessonId);

                if (lesson == null) {
                    lesson = new Lesson();
                    lesson.id = lessonId;
                    lesson.chapter = c;
                    lesson.position = position;
                    lesson.title = c.title + " · Bài " + position;
                    lesson.icon = "bookOpen";
                    lesson.x = position % 2 == 0 ? 80 : 20;
                    lesson.y = 15 + position * 18;
                    em.persist(lesson);
                }

                for (int q = 1; q <= 8; q++) {
                    long questionId = (lessonId - 1) * 8 + q;

                    if (get(Question.class, questionId) != null) {
                        continue;
                    }

                    Question question = new Question();

                    question.id = questionId;
                    question.lesson = lesson;
                    question.position = q;
                    question.title = c.title + " – từ mẫu " + q;
                    question.videoUrl = "";
                    question.explanation =
                        "[MOCK] Câu minh họa cấu trúc dữ liệu, cần biên soạn nội dung và video thật.";
                    question.correctOption = String.valueOf("ABCD".charAt((q - 1) % 4));
                    List<Map<String, String>> options = new ArrayList<>();

                    for (char letter : "ABCD".toCharArray()) {
                        options.add(
                            Map.of(
                                "id",
                                "" + letter,
                                "key",
                                "" + letter,
                                "title",
                                "Phương án " + letter,
                                "caption",
                                "Dữ liệu mẫu",
                                "desc",
                                "Dữ liệu mẫu",
                                "icon",
                                "hand"
                            )
                        );
                    }

                    question.optionsJson = encode(options);
                    em.persist(question);
                }
            }
        }
    }

    private void learning(AppUser user, int index) {
        List<Map<String, Object>> review = new ArrayList<>();

        for (long n = 1; n <= 3; n++) {
            final long lessonId = n;
            Lesson lesson = get(Lesson.class, n);
            List<Question> questions = questions(lesson);
            int reward = questions.size() * 10 + 50;
            String key = "mock-v1-lesson-" + n;
            Instant stamp = BASE.plusSeconds(index * 30 + n * 300);
            LessonAttempt attempt = ensure(
                LessonAttempt.class,
                "e.user=:u and e.lesson=:l and e.sessionKey=:key",
                Map.of("u", user, "l", lesson, "key", key),
                () -> {
                    LessonAttempt a = new LessonAttempt();

                    a.user = user;
                    a.lesson = lesson;
                    a.sessionKey = key;
                    a.hearts = 5;
                    a.startedAt = stamp;
                    a.finishedAt = stamp.plusSeconds(120);
                    a.score = 100;
                    a.awardedXp = reward;

                    return a;
                }
            );

            for (Question q : questions) {
                ensure(
                    Answer.class,
                    "e.attempt=:a and e.question=:q",
                    Map.of("a", attempt, "q", q),
                    () -> {
                        Answer a = new Answer();

                        a.attempt = attempt;
                        a.question = q;
                        a.selectedOption = q.correctOption;
                        a.correct = true;

                        return a;
                    }
                );
                review.add(
                    Map.of(
                        "id",
                        q.id,
                        "title",
                        q.title,
                        "correct",
                        true,
                        "selectedOptionId",
                        q.correctOption,
                        "correctOptionId",
                        q.correctOption
                    )
                );
            }

            ensure(
                LessonProgress.class,
                "e.user=:u and e.lesson=:l",
                Map.of("u", user, "l", lesson),
                () -> {
                    LessonProgress p = new LessonProgress();

                    p.user = user;
                    p.lesson = lesson;
                    p.bestScore = 100;
                    p.completed = true;
                    p.xpAwarded = true;

                    return p;
                }
            );
            ensure(
                XpEvent.class,
                "e.user=:u and e.source='lesson' and e.createdAt=:t",
                Map.of("u", user, "t", stamp.plusSeconds(120)),
                () -> {
                    XpEvent x = new XpEvent();

                    x.user = user;
                    x.source = "lesson";
                    x.amount = reward;
                    x.createdAt = stamp.plusSeconds(120);

                    return x;
                }
            );
        }

        Chapter chapter = get(Chapter.class, 1L);
        Instant stamp = BASE.plusSeconds(3600 + index * 30);

        ensure(
            QuizAttempt.class,
            "e.user=:u and e.chapter=:c and e.sessionKey='mock-v1-quiz'",
            Map.of("u", user, "c", chapter),
            () -> {
                QuizAttempt q = new QuizAttempt();

                q.user = user;
                q.chapter = chapter;
                q.sessionKey = "mock-v1-quiz";
                q.score = 100;
                q.totalQuestions = review.size();
                q.correctCount = review.size();
                q.awardedXp = 100;
                q.createdAt = stamp;
                q.reviewJson = encode(review);

                return q;
            }
        );
        ensure(
            XpEvent.class,
            "e.user=:u and e.source='quiz' and e.createdAt=:t",
            Map.of("u", user, "t", stamp),
            () -> {
                XpEvent x = new XpEvent();

                x.user = user;
                x.source = "quiz";
                x.amount = 100;
                x.createdAt = stamp;

                return x;
            }
        );
    }

    public Map<String, Long> counts() {
        Map<String, Class<?>> tables = new LinkedHashMap<>();

        tables.put("app_users", AppUser.class);
        tables.put("chapters", Chapter.class);
        tables.put("lessons", Lesson.class);
        tables.put("questions", Question.class);
        tables.put("lesson_attempts", LessonAttempt.class);
        tables.put("answers", Answer.class);
        tables.put("lesson_progress", LessonProgress.class);
        tables.put("quiz_attempts", QuizAttempt.class);
        tables.put("xp_events", XpEvent.class);
        tables.put("friendships", Friendship.class);
        tables.put("notifications", Notification.class);
        tables.put("call_sessions", CallSession.class);
        tables.put("call_reviews", CallReview.class);
        tables.put("call_reports", CallReport.class);
        tables.put("call_signals", CallSignal.class);
        tables.put("chat_messages", ChatMessage.class);
        tables.put("match_tickets", MatchTicket.class);
        tables.put("match_lock", MatchLock.class);
        tables.put("practice_sessions", PracticeSession.class);
        Map<String, Long> result = new LinkedHashMap<>();

        tables.forEach((table, type) ->
            result.put(
                table,
                em
                    .createQuery("select count(e) from " + type.getSimpleName() + " e", Long.class)
                    .getSingleResult()
            )
        );

        return result;
    }
}
