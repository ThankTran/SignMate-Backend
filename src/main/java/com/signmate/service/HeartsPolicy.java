package com.signmate.service;

import com.signmate.api.ApiException;
import com.signmate.domain.AppUser;
import java.time.*;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class HeartsPolicy {

    @Value("${app.hearts.max:5}")
    public int max;

    @Value("${app.hearts.regen-minutes:30}")
    public int regenMinutes;

    public int balance(AppUser user, Instant now) {
        return Math.min(
            max,
            user.hearts +
                (int) (Math.max(0, Duration.between(user.heartsUpdatedAt, now).getSeconds()) /
                    (regenMinutes * 60L))
        );
    }

    public Instant next(AppUser user) {
        return next(user, Instant.now());
    }

    public Instant next(AppUser user, Instant now) {
        if (balance(user, now) >= max) return null;
        long interval = regenMinutes * 60L;
        long elapsed = Math.max(0, Duration.between(user.heartsUpdatedAt, now).getSeconds());
        return user.heartsUpdatedAt.plusSeconds((elapsed / interval + 1) * interval);
    }

    public void refresh(AppUser user, Instant now) {
        int gained = balance(user, now) - user.hearts;

        if (gained > 0) {
            user.hearts += gained;
            user.heartsUpdatedAt =
                user.hearts == max
                    ? now
                    : user.heartsUpdatedAt.plusSeconds(gained * regenMinutes * 60L);
        }
    }

    public void require(AppUser user) {
        refresh(user, Instant.now());

        if (user.hearts <= 0) {
            throw new ApiException(
                HttpStatus.CONFLICT,
                "NO_HEARTS",
                "Wait for a heart to regenerate",
                Map.of("nextHeartAt", next(user))
            );
        }
    }

    public void spend(AppUser user) {
        if (user.hearts == max) {
            user.heartsUpdatedAt = Instant.now();
        }

        user.hearts = Math.max(0, user.hearts - 1);
    }
}
