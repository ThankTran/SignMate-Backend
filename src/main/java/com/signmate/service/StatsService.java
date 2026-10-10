package com.signmate.service;

import com.signmate.domain.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StatsService {

    private final OrmStore db;
    private final UserService users;
    private final LearningService learning;

    public StatsService(OrmStore db, UserService users, LearningService learning) {
        this.db = db;
        this.users = users;
        this.learning = learning;
    }

    private Instant startOfWeek() {
        return LocalDate.now(users.zone())
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(users.zone())
            .toInstant();
    }

    private long xpSince(AppUser user, Instant start) {
        return db
            .one(
                Long.class,
                "select sum(e.amount) from XpEvent e where e.user=:u and e.createdAt>=:start",
                Map.of("u", user, "start", start)
            )
            .orElse(0L);
    }

    public Map<String, Object> stats() {
        AppUser me = users.current();
        Map<String, Object> result = new LinkedHashMap<>();

        // Curriculum choice is independent from the XP-based Level.
        result.put("xp", me.xp);
        result.put("xpRemaining", (me.xp / 1000 + 1) * 1000 - me.xp);
        result.put("xpTarget", (me.xp / 1000 + 1) * 1000);
        result.put("streak", users.streak(me));
        result.put("bestStreak", me.bestStreak);
        result.put(
            "lessonsLearned",
            db.count(
                "select count(p) from LessonProgress p where p.user=:u and p.completed=true",
                Map.of("u", me)
            )
        );
        result.put("weeklyRank", weeklyRank(me));
        result.put(
            "allTimeRank",
            "public".equals(me.statsPrivacy)
                ? 1 +
                      db.count(
                          "select count(u) from AppUser u where u.statsPrivacy='public' and (u.xp>:xp or (u.xp=:xp and u.id<:id))",
                          Map.of("xp", me.xp, "id", me.id)
                      )
                : null
        );
        result.put(
            "xpToday",
            xpSince(me, LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant())
        );
        result.put("weeklyXp", xpSince(me, startOfWeek()));
        result.put("chapters", learning.learningPath());
        LocalDate monday = LocalDate.now(users.zone()).with(
            TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
        );
        List<XpEvent> events = db.list(
            XpEvent.class,
            "select e from XpEvent e where e.user=:u and e.createdAt>=:start",
            Map.of("u", me, "start", startOfWeek()),
            10000
        );
        List<Map<String, Object>> activity = new ArrayList<>();

        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            long xp = events
                .stream()
                .filter((e) -> e.createdAt.atZone(users.zone()).toLocalDate().equals(day))
                .mapToLong((e) -> e.amount)
                .sum();

            activity.add(Map.of("day", i == 6 ? "CN" : "T" + (i + 2), "date", day, "xp", xp));
        }

        result.put("weeklyActivity", activity);
        LocalDate today = LocalDate.now(users.zone());
        Instant historyStart = today.minusDays(89).atStartOfDay(users.zone()).toInstant();
        Map<String, Object> historyParams = Map.of("u", me, "start", historyStart);
        List<XpEvent> historyEvents = db.list(
            XpEvent.class,
            "select e from XpEvent e where e.user=:u and e.createdAt>=:start",
            historyParams,
            Integer.MAX_VALUE
        );
        List<LessonAttempt> attempts = db.list(
            LessonAttempt.class,
            "select a from LessonAttempt a where a.user=:u and a.finishedAt>=:start",
            historyParams,
            Integer.MAX_VALUE
        );
        List<PracticeSession> sessions = db.list(
            PracticeSession.class,
            "select s from PracticeSession s where s.user=:u and s.finishedAt>=:start",
            historyParams,
            Integer.MAX_VALUE
        );
        List<Map<String, Object>> history = new ArrayList<>();

        for (int i = 89; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            long dailyXp = historyEvents
                .stream()
                .filter((e) -> e.createdAt.atZone(users.zone()).toLocalDate().equals(day))
                .mapToLong((e) -> e.amount)
                .sum();
            long seconds =
                attempts
                    .stream()
                    .mapToLong((a) -> overlapSeconds(a.startedAt, a.finishedAt, day))
                    .sum() +
                sessions
                    .stream()
                    .mapToLong((a) -> overlapSeconds(a.startedAt, a.finishedAt, day))
                    .sum();

            history.add(Map.of("date", day, "xp", dailyXp, "studySeconds", seconds));
        }

        result.put("activityHistory", history);
        result.put("aiAccuracyHistory", List.of());
        result.put(
            "studyTimeDescription",
            "Thời gian của các phiên bài học và luyện tập đã kết thúc."
        );
        result.put("xpLevel", 1 + me.xp / 1000);
        result.put("curriculumLevel", me.curriculumLevel);

        return result;
    }

    private long overlapSeconds(Instant start, Instant end, LocalDate day) {
        if (start == null || end == null) {
            return 0;
        }

        Instant dayStart = day.atStartOfDay(users.zone()).toInstant(),
            dayEnd = day.plusDays(1).atStartOfDay(users.zone()).toInstant();
        Instant from = start.isAfter(dayStart) ? start : dayStart,
            to = end.isBefore(dayEnd) ? end : dayEnd;

        return Math.max(0, Duration.between(from, to).getSeconds());
    }

    public Map<String, Object> leaderboard(String scope, int limit) {
        AppUser me = users.current();

        if (!Set.of("all", "level").contains(scope)) {
            throw com.signmate.api.ApiException.badRequest("Scope must be all or level");
        }

        if (limit < 1 || limit > 100) {
            throw com.signmate.api.ApiException.badRequest("Limit must be 1..100");
        }

        String levelClause = scope.equals("level") ? " and u.xp>=:low and u.xp<:high" : "";
        Map<String, Object> params = new HashMap<>();

        params.put("start", startOfWeek());

        if (scope.equals("level")) {
            params.put("low", (me.xp / 1000) * 1000);
            params.put("high", (me.xp / 1000 + 1) * 1000);
        }

        // Aggregate in the database; never load all users or their events to compute the ranking.
        List<Object[]> rows = db.list(
            Object[].class,
            "select u, coalesce(sum(e.amount),0) from AppUser u left join XpEvent e on e.user=u and e.createdAt>=:start where u.statsPrivacy='public'" +
                levelClause +
                " group by u order by coalesce(sum(e.amount),0) desc,u.xp desc,u.id",
            params,
            limit
        );
        Map<String, Object> previousParams = new HashMap<>(params);

        previousParams.put(
            "previous",
            startOfWeek().atZone(users.zone()).minusWeeks(1).toInstant()
        );
        List<Object[]> previousRows = db.list(
            Object[].class,
            "select u.id, coalesce(sum(case when e.createdAt>=:previous and e.createdAt<:start then e.amount else 0 end),0) from AppUser u left join XpEvent e on e.user=u where u.statsPrivacy='public' and u.createdAt<:start" +
                levelClause +
                " group by u.id,u.xp order by coalesce(sum(case when e.createdAt>=:previous and e.createdAt<:start then e.amount else 0 end),0) desc,(u.xp-coalesce(sum(case when e.createdAt>=:start then e.amount else 0 end),0)) desc,u.id",
            previousParams,
            100
        );
        Map<Object, Integer> previousRanks = new HashMap<>();

        for (int i = 0; i < previousRows.size(); i++) {
            previousRanks.put(previousRows.get(i)[0], i + 1);
        }

        List<Map<String, Object>> entries = new ArrayList<>();
        int rank = 1;
        Set<UUID> friends = users.friendIds(me);

        for (Object[] row : rows) {
            AppUser u = (AppUser) org.hibernate.Hibernate.unproxy(row[0]);
            Map<String, Object> entry = new LinkedHashMap<>(
                users.publicCard(u, me, friends.contains(u.id))
            );

            entry.put("rank", rank++);
            entry.put("weeklyXp", row[1]);
            entry.put("totalXp", u.xp);
            entry.put("isMe", u.id.equals(me.id));
            entry.put("previousRank", previousRanks.get(u.id));
            entry.put("xpLevel", 1 + u.xp / 1000);
            entry.put("curriculumLevel", u.curriculumLevel);
            entries.add(entry);
        }

        return Map.of(
            "scope",
            scope,
            "weekStart",
            startOfWeek(),
            "entries",
            entries,
            "currentUser",
            users.publicCard(me, me, true)
        );
    }

    public Map<String, Object> dashboard() {
        Map<String, Object> stats = stats();

        return Map.of(
            "user",
            users.me(),
            "stats",
            stats,
            "chapters",
            stats.get("chapters"),
            "curriculumLevel",
            stats.get("curriculumLevel"),
            "xpLevel",
            stats.get("xpLevel"),
            "xpRemaining",
            stats.get("xpRemaining"),
            "dailyQuests",
            dailyQuests()
        );
    }

    private Long weeklyRank(AppUser me) {
        if (!"public".equals(me.statsPrivacy)) {
            return null;
        }

        // Match the leaderboard's weekly XP, lifetime XP and stable UUID tie breakers.
        String sum =
            "(select coalesce(sum(e.amount),0) from XpEvent e where e.user=u and e.createdAt>=:start)";
        return (
            1 +
            db.count(
                "select count(u) from AppUser u where u.statsPrivacy='public' and (" +
                    sum +
                    ">:weekly or (" +
                    sum +
                    "=:weekly and (u.xp>:xp or (u.xp=:xp and u.id<:id))))",
                Map.of(
                    "start",
                    startOfWeek(),
                    "weekly",
                    xpSince(me, startOfWeek()),
                    "xp",
                    me.xp,
                    "id",
                    me.id
                )
            )
        );
    }

    private List<Map<String, Object>> dailyQuests() {
        AppUser me = users.current();
        Instant start = LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant();
        Map<String, Object> params = Map.of("u", me, "start", start);
        boolean lesson =
            db.count(
                "select count(p) from LessonProgress p where p.user=:u and p.theoryCompletedAt>=:start",
                params
            ) > 0;
        boolean quiz =
            db.count(
                "select count(a) from LessonAttempt a where a.user=:u and a.finishedAt>=:start and a.score>=70",
                params
            ) > 0 ||
            db.count(
                "select count(a) from QuizAttempt a where a.user=:u and a.createdAt>=:start and a.score>=70",
                params
            ) > 0;
        List<XpEvent> events = db.list(
            XpEvent.class,
            "select e from XpEvent e where e.user=:u and e.createdAt>=:start",
            params,
            Integer.MAX_VALUE
        );
        boolean signs = events.stream().anyMatch((event) -> "signs".equals(event.source));

        // PracticeService currently reports not_configured: do not advertise an AI quest
        // that cannot be completed with a real scored result.
        return List.of(
            quest("lesson", "Hoàn thành bài học hôm nay", lesson, events),
            quest("quiz", "Vượt qua bài kiểm tra hôm nay", quiz, events),
            quest("signs", "Trả lời đúng 5 câu liên tiếp", signs, events)
        );
    }

    private Map<String, Object> quest(
        String type,
        String label,
        boolean done,
        List<XpEvent> events
    ) {
        long xp = events
            .stream()
            .filter((e) ->
                "quiz".equals(type)
                    ? Set.of("lesson", "quiz").contains(e.source)
                    : !"lesson".equals(type) && type.equals(e.source)
            )
            .mapToLong((e) -> e.amount)
            .sum();

        return Map.of("id", type, "type", type, "label", label, "done", done, "xp", xp);
    }
}
