package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "friendships", uniqueConstraints = @UniqueConstraint(columnNames = { "pair_key" }))
public class Friendship {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @Column(name = "pair_key", nullable = false, length = 73)
    public String pairKey;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id")
    public AppUser sender;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id")
    public AppUser recipient;

    @Column(nullable = false, length = 20)
    public String status = "pending";

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public Instant rejectedAt;

    public AppUser getSender() {
        return (AppUser) org.hibernate.Hibernate.unproxy(sender);
    }

    public AppUser getRecipient() {
        return (AppUser) org.hibernate.Hibernate.unproxy(recipient);
    }
}
