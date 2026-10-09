package com.signmate.service;

import com.signmate.api.ApiException;
import com.signmate.api.Requests;
import com.signmate.domain.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PracticeService {

    private final OrmStore db;
    private final UserService users;
    private final XpPolicy xp;

    @org.springframework.beans.factory.annotation.Value("${app.practice.daily-limit:5}")
    private int dailyLimit;

    public PracticeService(OrmStore db, UserService users, XpPolicy xp) {
        this.db = db;
        this.users = users;
        this.xp = xp;
    }

    public Map<String, Object> start(Requests.Practice request) {
        AppUser me = users.currentForUpdate();
        PracticeSession p = db
            .one(
                PracticeSession.class,
                "select p from PracticeSession p where p.user=:u and p.sessionKey=:s",
                Map.of("u", me, "s", request.userSessionId())
            )
            .orElse(null);

        if (p == null) {
            Instant today = LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant();

            if (
                db.count(
                    "select count(p) from PracticeSession p where p.user=:u and p.startedAt>=:today",
                    Map.of("u", me, "today", today)
                ) >= dailyLimit
            ) {
                throw ApiException.conflict(
                    "PRACTICE_DAILY_LIMIT",
                    "Daily practice session limit reached"
                );
            }

            p = new PracticeSession();
            p.user = me;
            p.sessionKey = request.userSessionId();
            p.sign = request.sign();
            db.save(p);
        }

        Map<String, Object> result = view(p);
        Instant today = LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant();
        long used = db.count(
            "select count(p) from PracticeSession p where p.user=:u and p.startedAt>=:today",
            Map.of("u", me, "today", today)
        );

        result.put("remainingSessions", Math.max(0, dailyLimit - used));

        return result;
    }

    public Map<String, Object> finish(UUID id) {
        AppUser me = users.currentForUpdate();
        PracticeSession p = db.get(PracticeSession.class, id);

        if (!p.getUser().id.equals(me.id)) {
            throw ApiException.missing("Practice session");
        }

        if (p.finishedAt == null) {
            p.finishedAt = Instant.now();
            p.awardedXp = p.verified ? xp.practicePerSession : 0;
            users.award(me, p.awardedXp, "practice");
            users.touchActive(me);
        }

        return view(p);
    }

    public List<Map<String, Object>> history() {
        AppUser me = users.current();

        return db
            .list(
                PracticeSession.class,
                "select p from PracticeSession p where p.user=:u order by p.startedAt desc",
                Map.of("u", me),
                100
            )
            .stream()
            .map(this::view)
            .toList();
    }

    private Map<String, Object> view(PracticeSession p) {
        Map<String, Object> r = new LinkedHashMap<>();

        r.put("id", p.id);
        r.put("sign", p.sign);
        r.put("startedAt", p.startedAt);
        r.put("finishedAt", p.finishedAt);
        r.put(
            "durationSeconds",
            p.finishedAt == null ? 0 : Duration.between(p.startedAt, p.finishedAt).getSeconds()
        );
        r.put("aiStatus", "not_configured");
        r.put("accuracy", null);
        r.put("verified", p.verified);
        r.put("awardedXp", p.awardedXp);
        r.put("xp", p.awardedXp);
        r.put("dailyLimit", dailyLimit);

        return r;
    }
}
