package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "match_tickets", uniqueConstraints = @UniqueConstraint(columnNames = { "user_id" }))
public class MatchTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @Column(nullable = false, length = 150)
    public String topic;

    @Column(nullable = false)
    public Instant expiresAt;

    @Column(nullable = false, length = 1000)
    public String topicsJson = "[]";

    @Column(nullable = false)
    public Instant queuedAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    public CallSession call;

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }

    public CallSession getCall() {
        return (CallSession) org.hibernate.Hibernate.unproxy(call);
    }
}
