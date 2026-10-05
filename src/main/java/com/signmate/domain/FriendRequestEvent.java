package com.signmate.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "friend_request_events")
public class FriendRequestEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id")
    public AppUser sender;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();
}
