package com.signmate.service;

import com.signmate.api.ApiException;
import jakarta.persistence.*;
import java.time.Instant;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountDeletionService {

    @PersistenceContext
    private EntityManager em;

    private final UserService users;
    private final LocalAuthService auth;

    public AccountDeletionService(UserService users, LocalAuthService auth) {
        this.users = users;
        this.auth = auth;
    }

    @Transactional
    public void deleteCurrent() {
        deleteCurrent(null);
    }

    @Transactional
    public void deleteCurrent(String password) {
        Jwt jwt = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Number authTime = jwt.getClaim("auth_time");
        long now = Instant.now().getEpochSecond();
        var current = users.currentForUpdate();

        if (current.passwordHash != null) {
            auth.verify(current, password == null ? "" : password);
        } else if (
            authTime == null || now - authTime.longValue() > 300 || authTime.longValue() > now + 60
        ) {
            throw ApiException.forbidden(
                "RECENT_AUTH_REQUIRED",
                "Vui lòng xác thực lại trước khi xóa tài khoản."
            );
        }

        var user = users.currentForUpdate();

        em.flush();
        execute("delete from practice_appointments where sender_id=:uid or recipient_id=:uid", user.id);
        execute("delete from user_blocks where blocker_id=:uid or blocked_id=:uid", user.id);
        execute("delete from friend_request_events where sender_id=:uid", user.id);
        // Product policy: hard deletion removes shared call history and both sides
        // of messages/reviews/signals. This favors erasure over counterpart retention.
        // Keep this explicit until anonymized retention is approved.
        String calls = "select id from call_sessions where caller_id=:uid or callee_id=:uid";

        for (String table : new String[] {
            "call_reviews",
            "call_reports",
            "call_signals",
            "chat_messages",
            "match_tickets"
        }) {
            execute(
                "delete from " + table + " where user_id=:uid or call_id in (" + calls + ")",
                user.id
            );
        }

        execute("delete from call_sessions where caller_id=:uid or callee_id=:uid", user.id);
        execute("delete from friendships where sender_id=:uid or recipient_id=:uid", user.id);
        execute(
            "delete from answers where attempt_id in (select id from lesson_attempts where user_id=:uid)",
            user.id
        );
        for (String table : new String[] {
            "lesson_attempts",
            "lesson_progress",
            "quiz_attempts",
            "quiz_sessions",
            "xp_events",
            "practice_sessions",
            "notifications"
        }) {
            execute("delete from " + table + " where user_id=:uid", user.id);
        }

        execute("delete from app_users where id=:uid", user.id);
        em.clear();
    }

    private void execute(String sql, Object id) {
        em.createNativeQuery(sql).setParameter("uid", id).executeUpdate();
    }
}
