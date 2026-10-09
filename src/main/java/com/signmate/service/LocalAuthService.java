package com.signmate.service;

import com.signmate.api.ApiException;
import com.signmate.domain.AppUser;
import com.signmate.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocalAuthService {

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummyHash = passwords.encode(UUID.randomUUID().toString());
    private final SecureRandom random = new SecureRandom();

    public LocalAuthService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    private String email(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    private void validatePassword(String password) {
        if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.");
        }
    }

    @Transactional
    public void register(String name, String email, String password) {
        validatePassword(password);
        String normalized = email(email);

        if (users.findByLoginEmail(normalized).isPresent()) {
            throw ApiException.conflict("EMAIL_IN_USE", "Email này đã được đăng ký.");
        }

        AppUser u = new AppUser();

        u.firebaseUid = "local-" + UUID.randomUUID();
        u.name = UserService.cleanName(name);
        u.email = normalized;
        u.loginEmail = normalized;
        u.passwordHash = passwords.encode(password);
        users.saveAndFlush(u);
    }

    @Transactional
    public Map<String, Object> login(String email, String password) {
        AppUser u = users.findByLoginEmail(email(email)).orElse(null);
        boolean matches = false;
        try {
            if (password.getBytes(StandardCharsets.UTF_8).length <= 72) matches = passwords.matches(
                password,
                u == null ? dummyHash : u.passwordHash
            );
        } catch (IllegalArgumentException invalidHash) {
            // Invalid stored hashes and oversized credentials are authentication failures.
        }

        if (u == null || !matches) {
            throw new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Email hoặc mật khẩu không đúng."
            );
        }

        return session(u);
    }

    private Map<String, Object> session(AppUser u) {
        byte[] bytes = new byte[32];

        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now(),
            expires = now.plusSeconds(7 * 24 * 3600);

        jdbc.update(
            "delete from account_sessions where expires_at < ?",
            java.sql.Timestamp.from(now)
        );
        jdbc.update(
            "insert into account_sessions(token_hash,user_id,created_at,expires_at) values (?,?,?,?)",
            hash(token),
            u.id,
            java.sql.Timestamp.from(now),
            java.sql.Timestamp.from(expires)
        );

        return Map.of(
            "token",
            token,
            "expiresAt",
            expires,
            "user",
            Map.of("uid", u.id, "email", u.email, "displayName", u.name)
        );
    }

    public Jwt decode(String token) {
        if (!token.matches("[A-Za-z0-9_-]{43}")) {
            throw new BadJwtException("Invalid session");
        }

        var sessions = jdbc.query(
            "select u.firebase_uid,s.created_at,s.expires_at from account_sessions s join app_users u on u.id=s.user_id where s.token_hash=? and s.expires_at>?",
            (rs, n) ->
                Jwt.withTokenValue(token)
                    .header("alg", "opaque")
                    .subject(rs.getString(1))
                    .issuedAt(rs.getTimestamp(2).toInstant())
                    .expiresAt(rs.getTimestamp(3).toInstant())
                    .claim("auth_time", rs.getTimestamp(2).toInstant().getEpochSecond())
                    .build(),
            hash(token),
            java.sql.Timestamp.from(Instant.now())
        );

        if (sessions.isEmpty()) {
            throw new BadJwtException("Session expired or revoked");
        }

        return sessions.get(0);
    }

    public void logout(String token) {
        jdbc.update("delete from account_sessions where token_hash=?", hash(token));
    }

    public void verify(AppUser u, String password) {
        if (u.passwordHash == null || !passwords.matches(password, u.passwordHash)) {
            throw new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Mật khẩu hiện tại không đúng."
            );
        }
    }

    @Transactional
    public Map<String, Object> changePassword(String uid, String current, String next) {
        AppUser u = users.lockByUid(uid).orElseThrow();

        verify(u, current);
        validatePassword(next);
        u.passwordHash = passwords.encode(next);
        users.saveAndFlush(u);
        jdbc.update("delete from account_sessions where user_id=?", u.id);

        return session(u);
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
