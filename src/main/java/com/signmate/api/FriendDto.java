package com.signmate.api;

import java.time.Instant;
import java.util.UUID;

public record FriendDto(
    UUID id,
    String name,
    String avatar,
    Integer level,
    Integer xp,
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
