package com.signmate.api;

import java.time.Instant;
import java.util.UUID;

public record FriendDto(
    UUID id,
    String name,
    String avatar,
    int level,
    int xp,
    String curriculumLevel,
    String userType,
    Instant lastSeenAt,
    boolean isOnline,
    long mutualFriends,
    UUID friendshipId,
    String status,
    String direction,
    Instant createdAt
) {}
