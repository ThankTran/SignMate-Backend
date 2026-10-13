package com.signmate.service;

import com.signmate.api.*;
import com.signmate.domain.*;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SocialService {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.context.ApplicationEventPublisher events;

    private final OrmStore db;
    private final UserService users;

    public SocialService(OrmStore db, UserService users) {
        this.db = db;
        this.users = users;
    }

    public List<FriendDto> search(String query) {
        AppUser me = users.current();

        if (query == null || query.trim().length() < 2 || query.length() > 100) {
            return List.of();
        }

        String escaped = query
            .trim()
            .toLowerCase(Locale.ROOT)
            .replace("!", "!!")
            .replace("%", "!%")
            .replace("_", "!_");

        return db
            .list(
                AppUser.class,
                "select u from AppUser u where u.id<>:id and u.profilePrivacy='public' and not exists (select b.id from UserBlock b where (b.blocker.id=:id and b.blocked=u) or (b.blocked.id=:id and b.blocker=u)) and (lower(u.name) like :q escape '!' or lower(cast(u.id as string)) like :q escape '!') order by u.name,u.id",
                Map.of("id", me.id, "q", "%" + escaped + "%"),
                30
            )
            .stream()
            .map((other) ->
                friendDto(
                    other,
                    me,
                    db
                        .one(
                            Friendship.class,
                            "select f from Friendship f where f.pairKey=:key",
                            Map.of("key", pairKey(me.id, other.id))
                        )
                        .orElse(null)
                )
            )
            .toList();
    }

    public boolean areFriends(AppUser a, AppUser b) {
        if (blocked(a, b)) {
            return false;
        }

        return (
            db.count(
                "select count(f) from Friendship f where f.pairKey=:key and f.status='accepted'",
                Map.of("key", pairKey(a.id, b.id))
            ) > 0
        );
    }

    private String pairKey(UUID a, UUID b) {
        return a.toString().compareTo(b.toString()) < 0 ? a + ":" + b : b + ":" + a;
    }

    public List<FriendDto> friends(String state) {
        return friends(state, null);
    }

    public List<FriendDto> friends(String state, String direction) {
        AppUser me = users.current();

        if (!Set.of("accepted", "pending").contains(state)) {
            throw ApiException.conflict("Unknown friendship state");
        }

        if (direction != null && !Set.of("incoming", "outgoing").contains(direction)) {
            throw ApiException.conflict(
                "VALIDATION_ERROR",
                "Direction must be incoming or outgoing"
            );
        }

        String side =
            direction == null
                ? "(f.sender=:u or f.recipient=:u)"
                : direction.equals("incoming")
                  ? "f.recipient=:u"
                  : "f.sender=:u";

        return db
            .list(
                Friendship.class,
                "select f from Friendship f where " +
                    side +
                    " and f.status=:s order by f.createdAt desc",
                Map.of("u", me, "s", state),
                100
            )
            .stream()
            .map((f) -> friendView(f, me))
            .toList();
    }

    private FriendDto friendView(Friendship f, AppUser me) {
        AppUser other = f.getSender().id.equals(me.id) ? f.getRecipient() : f.getSender();

        return friendDto(other, me, f);
    }

    private FriendDto friendDto(AppUser other, AppUser me, Friendship f) {
        boolean friend = f != null && "accepted".equals(f.status);
        Map<String, Object> card = users.publicCard(other, me, friend);
        long mutual = UserService.visible(other.friendListPrivacy, other.id.equals(me.id), friend)
            ? db.count(
                  "select count(a) from Friendship a join Friendship b on ((a.sender=:me and (b.sender=a.recipient or b.recipient=a.recipient)) or (a.recipient=:me and (b.sender=a.sender or b.recipient=a.sender))) where a.status='accepted' and b.status='accepted' and a.sender<>:other and a.recipient<>:other and (b.sender=:other or b.recipient=:other)",
                  Map.of("me", me, "other", other)
              )
            : 0;

        return new FriendDto(
            other.id,
            other.name,
            other.name.substring(0, other.name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT),
            (Integer) card.get("level"),
            (Integer) card.get("xp"),
            (String) card.get("curriculumLevel"),
            (String) card.get("userType"),
            (Instant) card.get("lastSeenAt"),
            (Boolean) card.get("isOnline"),
            mutual,
            f == null ? null : f.id,
            f == null ? "none" : f.status,
            f == null ? null : f.getSender().id.equals(me.id) ? "outgoing" : "incoming",
            f == null ? null : f.createdAt
        );
    }

    public Map<String, Object> ping() {
        AppUser me = users.current();
        Instant now = Instant.now();
        boolean updated = me.lastSeenAt == null || !me.lastSeenAt.isAfter(now.minusSeconds(30));

        if (updated) {
            db.update(
                "update AppUser u set u.lastSeenAt=:now where u.id=:id",
                Map.of("now", now, "id", me.id)
            );
            db.refresh(me);
        }

        return Map.of(
            "lastSeenAt",
            me.lastSeenAt,
            "isOnline",
            true,
            "updated",
            updated,
            "retryAfterSeconds",
            30
        );
    }

    public FriendDto request(Requests.FriendRequest request) {
        AppUser me = users.current();
        AppUser other = db.get(AppUser.class, request.userId());

        if (me.id.equals(other.id)) {
            throw ApiException.conflict("SELF_REQUEST", "Cannot send a friend request to yourself");
        }

        lockPair(me, other);

        if (blocked(me, other)) {
            throw ApiException.forbidden("USER_BLOCKED", "Cannot connect with this user");
        }

        String pair = pairKey(me.id, other.id);
        Friendship existing = db
            .one(
                Friendship.class,
                "select f from Friendship f where f.pairKey=:key",
                Map.of("key", pair)
            )
            .orElse(null);

        if (
            existing != null &&
            "pending".equals(existing.status) &&
            existing.getRecipient().id.equals(me.id)
        ) {
            existing.status = "accepted";
            users.notify(other, "friend-accepted", me.name + " đã chấp nhận lời mời kết bạn.");

            return friendView(existing, me);
        }

        if (existing != null && Set.of("pending", "accepted").contains(existing.status)) {
            return friendView(existing, me);
        }

        if (
            existing != null &&
            existing.rejectedAt != null &&
            existing.rejectedAt.isAfter(Instant.now().minusSeconds(7 * 86400))
        ) {
            throw ApiException.conflict(
                "REQUEST_COOLDOWN",
                "Wait seven days before sending another request"
            );
        }

        Instant today = java.time.LocalDate.now(users.zone())
            .atStartOfDay(users.zone())
            .toInstant();

        if (
            db.count(
                "select count(e) from FriendRequestEvent e where e.sender=:u and e.createdAt>=:today",
                Map.of("u", me, "today", today)
            ) >= 30
        ) {
            throw new ApiException(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                "FRIEND_REQUEST_LIMIT",
                "Daily friend request limit reached"
            );
        }

        Friendship f = existing == null ? new Friendship() : existing;

        f.sender = me;
        f.recipient = other;
        f.pairKey = pair;
        f.status = "pending";
        f.createdAt = Instant.now();
        f.rejectedAt = null;

        if (existing == null) {
            db.save(f);
        }

        FriendRequestEvent event = new FriendRequestEvent();

        event.sender = me;
        db.save(event);
        users.notify(other, "friend-request", me.name + " đã gửi lời mời kết bạn.");

        return friendView(f, me);
    }

    public Object decide(UUID id, Requests.Decision request) {
        AppUser me = users.currentForUpdate();
        Friendship f = db.lock(Friendship.class, id);

        if (!f.getRecipient().id.equals(me.id)) {
            throw ApiException.forbidden("Only the recipient can decide a friend request");
        }

        if (!f.status.equals("pending")) {
            throw ApiException.conflict("REQUEST_HANDLED", "Request already handled");
        }

        if (request.action().equals("reject")) {
            f.status = "rejected";
            f.rejectedAt = Instant.now();

            return Map.of("status", "rejected", "undoUntil", f.rejectedAt.plusSeconds(30));
        }

        f.status = "accepted";
        users.notify(f.getSender(), "friend-accepted", me.name + " đã chấp nhận lời mời kết bạn.");

        return friendView(f, me);
    }

    public void removeFriend(UUID id) {
        AppUser me = users.current();
        Friendship f = db.lock(Friendship.class, id);

        if (!f.getSender().id.equals(me.id) && !f.getRecipient().id.equals(me.id)) {
            throw ApiException.forbidden("Not your friendship");
        }

        if ("rejected".equals(f.status)) {
            throw ApiException.conflict(
                "REQUEST_COOLDOWN",
                "Rejected request is retained during cooldown"
            );
        }

        db.remove(f);
    }

    private void lockPair(AppUser a, AppUser b) {
        boolean first = a.id.toString().compareTo(b.id.toString()) < 0;

        db.lock(AppUser.class, first ? a.id : b.id);
        db.lock(AppUser.class, first ? b.id : a.id);
    }

    public boolean blocked(AppUser a, AppUser b) {
        return (
            db.count(
                "select count(b) from UserBlock b where (b.blocker=:a and b.blocked=:b) or (b.blocker=:b and b.blocked=:a)",
                Map.of("a", a, "b", b)
            ) > 0
        );
    }

    public FriendDto undoRejection(UUID id) {
        AppUser me = users.current();
        Friendship f = db.lock(Friendship.class, id);

        if (!f.getRecipient().id.equals(me.id)) {
            throw ApiException.missing("Request");
        }

        if (
            !"rejected".equals(f.status) ||
            f.rejectedAt == null ||
            f.rejectedAt.isBefore(Instant.now().minusSeconds(30))
        ) {
            throw ApiException.conflict("UNDO_EXPIRED", "Undo window expired");
        }

        if (blocked(me, f.getSender())) {
            throw ApiException.forbidden("USER_BLOCKED", "Cannot restore blocked request");
        }

        f.status = "pending";
        f.rejectedAt = null;

        return friendView(f, me);
    }

    public Map<String, Object> block(UUID id) {
        AppUser me = users.current(),
            other = db.get(AppUser.class, id);

        if (me.id.equals(id)) {
            throw ApiException.conflict("SELF_REQUEST", "Cannot block yourself");
        }

        lockPair(me, other);

        if (
            db.count(
                "select count(b) from UserBlock b where b.blocker=:me and b.blocked=:other",
                Map.of("me", me, "other", other)
            ) == 0
        ) {
            UserBlock block = new UserBlock();

            block.blocker = me;
            block.blocked = other;
            db.save(block);
        }

        db.one(
            Friendship.class,
            "select f from Friendship f where f.pairKey=:key",
            Map.of("key", pairKey(me.id, id))
        ).ifPresent((f) -> {
            if (!"rejected".equals(f.status)) {
                f.status = "blocked";
            }
        });

        List<CallSession> calls = db.list(
            CallSession.class,
            "select c from CallSession c where ((c.caller=:me and c.callee=:other) or (c.caller=:other and c.callee=:me)) and c.status in ('invited','active') order by c.id",
            Map.of("me", me, "other", other),
            Integer.MAX_VALUE
        );
        for (CallSession candidate : calls) {
            CallSession c = db.lock(CallSession.class, candidate.id);
            db.refresh(c);
            if (!Set.of("invited", "active").contains(c.status)) continue;
            c.status = c.startedAt == null ? "cancelled" : "ended";
            c.endedAt = Instant.now();
            events.publishEvent(new CallEvents.Event(c.id, "state", Map.of("status", c.status)));
        }
        db.update(
            "delete from MatchTicket t where t.user=:me or t.user=:other",
            Map.of("me", me, "other", other)
        );
        return Map.of("blocked", true);
    }

    public void unblock(UUID id) {
        AppUser me = users.current();
        lockPair(me, db.get(AppUser.class, id));
        // Unblock does not restore friendship; a new request is required.
        db.one(
            Friendship.class,
            "select f from Friendship f where f.pairKey=:key and f.status='blocked'",
            Map.of("key", pairKey(me.id, id))
        ).ifPresent(db::remove);

        db.update(
            "delete from UserBlock b where b.blocker=:me and b.blocked.id=:id",
            Map.of("me", me, "id", id)
        );
    }

    private void requirePrivacy(AppUser me, AppUser other, String privacy) {
        if (me.id.equals(other.id)) {
            return;
        }

        if (
            blocked(me, other) ||
            (!"public".equals(privacy) && !("friends".equals(privacy) && areFriends(me, other)))
        ) {
            throw ApiException.forbidden("PROFILE_PRIVATE", "This information is private");
        }
    }

    public Map<String, Object> publicProfile(UUID id) {
        AppUser me = users.current(),
            other = db.get(AppUser.class, id);

        requirePrivacy(me, other, other.profilePrivacy);
        Map<String, Object> profile = new LinkedHashMap<>(users.publicCard(other));

        profile.put("bio", other.bio);
        profile.put("userType", other.userType);

        return profile;
    }

    public List<Map<String, Object>> publicFriends(UUID id) {
        AppUser me = users.current(),
            other = db.get(AppUser.class, id);

        requirePrivacy(me, other, other.friendListPrivacy);

        return db
            .list(
                Friendship.class,
                "select f from Friendship f where (f.sender=:u or f.recipient=:u) and f.status='accepted'",
                Map.of("u", other),
                100
            )
            .stream()
            .map((f) -> f.getSender().id.equals(id) ? f.getRecipient() : f.getSender())
            .filter((u) -> !blocked(me, u))
            .map(users::publicCard)
            .toList();
    }

    public List<Map<String, Object>> notifications() {
        AppUser me = users.current();

        return db
            .list(
                Notification.class,
                "select n from Notification n where n.user=:u order by n.createdAt desc",
                Map.of("u", me),
                100
            )
            .stream()
            .map((n) ->
                Map.<String, Object>of(
                    "id",
                    n.id,
                    "type",
                    n.type,
                    "message",
                    n.message,
                    "read",
                    n.readAt != null,
                    "createdAt",
                    n.createdAt
                )
            )
            .toList();
    }

    public Map<String, Object> readNotification(UUID id) {
        AppUser me = users.current();
        Notification n = db.get(Notification.class, id);

        if (!n.getUser().id.equals(me.id)) {
            throw ApiException.missing("Notification");
        }

        if (n.readAt == null) {
            n.readAt = Instant.now();
        }

        return Map.of("id", id, "read", true);
    }

    public Map<String, Object> unreadCount() {
        return Map.of(
            "count",
            db.count(
                "select count(n) from Notification n where n.user=:u and n.readAt is null",
                Map.of("u", users.current())
            )
        );
    }

    public Map<String, Object> readAllNotifications() {
        int updated = db.update(
            "update Notification n set n.readAt=:now where n.user=:u and n.readAt is null",
            Map.of("u", users.current(), "now", Instant.now())
        );

        return Map.of("updated", updated, "count", 0);
    }
}
