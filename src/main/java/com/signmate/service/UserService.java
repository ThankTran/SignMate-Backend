package com.signmate.service;

import com.signmate.api.Requests;
import com.signmate.domain.*;
import com.signmate.repository.UserRepository;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserService {

    private final UserRepository users;
    private final OrmStore store;
    private final ZoneId zone;
    private final UserCreationService creation;

    public UserService(
        UserRepository users,
        OrmStore store,
        UserCreationService creation,
        @Value("${app.zone}") String zone
    ) {
        this.users = users;
        this.store = store;
        this.creation = creation;
        this.zone = ZoneId.of(zone);
    }

    public AppUser current() {
        Jwt jwt = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Optional<AppUser> existing = users.findByFirebaseUid(jwt.getSubject());

        if (existing.isPresent()) {
            return existing.get();
        }

        try {
            creation.create(
                jwt.getSubject(),
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("email")
            );
        } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
            return users.findByFirebaseUid(jwt.getSubject()).orElseThrow(() -> duplicate);
        }

        return users.findByFirebaseUid(jwt.getSubject()).orElseThrow();
    }

    public AppUser currentForUpdate() {
        Jwt jwt = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Optional<AppUser> existing = users.lockByUid(jwt.getSubject());

        if (existing.isPresent()) {
            return existing.get();
        }

        current();

        return users.lockByUid(jwt.getSubject()).orElseThrow();
    }

    public Map<String, Object> completeOnboarding() {
        AppUser u = current();

        u.onboardingComplete = true;

        return profile(u);
    }

    public Map<String, Object> me() {
        return profile(current());
    }

    public static String cleanName(String value) {
        String name = value == null ? "" : value.replaceAll("[\\p{Cc}\\p{Cf}]", "").strip();

        if (name.isBlank()) {
            return "Người học";
        }

        return name.substring(
            0,
            name.offsetByCodePoints(0, Math.min(100, name.codePointCount(0, name.length())))
        );
    }

    @Deprecated
    public Map<String, Object> sync(String name) {
        AppUser user = current();

        if ("Người học".equals(user.name) && name != null && !name.isBlank()) {
            user.name = cleanName(name);
        }

        return profile(user);
    }

    public Map<String, Object> updateCurriculumLevel(String level) {
        AppUser user = current();

        user.curriculumLevel = level;
        user.hasSetLevel = true;

        return profile(user);
    }

    public Map<String, Object> update(Requests.Profile request) {
        AppUser u = current();

        u.name = cleanName(request.name());
        u.bio = request.bio().replaceAll("[\\p{Cc}\\p{Cf}]", "").strip();
        u.userType = request.userType();
        u.profilePrivacy = request.privacy().profile();
        u.friendListPrivacy = request.privacy().friendList();
        u.statsPrivacy = request.privacy().stats();

        if (request.curriculumLevel() != null) {
            u.curriculumLevel = request.curriculumLevel();
        }

        return profile(u);
    }

    public Map<String, Object> profile(AppUser u) {
        Map<String, Object> result = new LinkedHashMap<>(publicCard(u, u, true));

        result.put("onboardingComplete", u.onboardingComplete);
        result.put("bio", u.bio);
        result.put("userType", u.userType);
        result.put("email", u.email);
        result.put("hasSetLevel", u.hasSetLevel);
        result.put(
            "privacy",
            Map.of(
                "profile",
                u.profilePrivacy,
                "friendList",
                u.friendListPrivacy,
                "stats",
                u.statsPrivacy
            )
        );

        return result;
    }

    public Set<UUID> friendIds(AppUser viewer) {
        return new HashSet<>(
            store.list(
                UUID.class,
                "select case when f.sender=:u then f.recipient.id else f.sender.id end from Friendship f where (f.sender=:u or f.recipient=:u) and f.status='accepted' and not exists (select b.id from UserBlock b where (b.blocker=f.sender and b.blocked=f.recipient) or (b.blocker=f.recipient and b.blocked=f.sender))",
                Map.of("u", viewer),
                Integer.MAX_VALUE
            )
        );
    }

    public static boolean visible(String privacy, boolean owner, boolean friend) {
        return owner || "public".equals(privacy) || (friend && "friends".equals(privacy));
    }

    public Map<String, Object> publicCard(AppUser u) {
        AppUser viewer = current();
        return publicCard(u, viewer, friendIds(viewer).contains(u.id));
    }

    public Map<String, Object> publicCard(AppUser u, AppUser viewer, boolean friend) {
        boolean owner = u.id.equals(viewer.id);
        boolean profile = visible(u.profilePrivacy, owner, friend);
        boolean stats = visible(u.statsPrivacy, owner, friend);
        boolean presence = profile && visible(u.friendListPrivacy, owner, friend);
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("id", u.id);
        card.put("name", u.name);
        card.put(
            "avatar",
            u.name.substring(0, u.name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT)
        );
        card.put("level", stats ? 1 + u.xp / 1000 : null);
        card.put("xp", stats ? u.xp : null);
        card.put("curriculumLevel", profile ? u.curriculumLevel : null);
        card.put("userType", profile ? u.userType : null);
        card.put("lastSeenAt", presence ? u.lastSeenAt : null);
        card.put(
            "isOnline",
            presence && u.lastSeenAt != null && u.lastSeenAt.isAfter(Instant.now().minusSeconds(90))
        );
        return card;
    }

    public void award(AppUser u, int amount, String source) {
        if (amount <= 0) {
            return;
        }

        u = users.lockByUid(u.firebaseUid).orElseThrow();
        u.xp += amount;
        touchActive(u);
        XpEvent event = new XpEvent();

        event.user = u;
        event.amount = amount;
        event.source = source;
        store.save(event);
    }

    public void touchActive(AppUser u) {
        LocalDate today = LocalDate.now(zone);

        if (!today.equals(u.lastActiveDate)) {
            u.streak = today.minusDays(1).equals(u.lastActiveDate) ? u.streak + 1 : 1;
            u.bestStreak = Math.max(u.bestStreak, u.streak);
            u.lastActiveDate = today;
        }
    }

    public int streak(AppUser u) {
        return u.lastActiveDate != null &&
            !u.lastActiveDate.isBefore(LocalDate.now(zone).minusDays(1))
            ? u.streak
            : 0;
    }

    public ZoneId zone() {
        return zone;
    }

    public void notify(AppUser u, String type, String message) {
        Notification n = new Notification();

        n.user = u;
        n.type = type;
        n.message = message;
        store.save(n);
    }
}
