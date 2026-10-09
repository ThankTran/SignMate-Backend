package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "practice_sessions",
    uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "session_key" })
)
public class PracticeSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @Column(name = "session_key", nullable = false, length = 128)
    public String sessionKey;

    @Column(nullable = false, length = 100)
    public String sign;

    @Column(nullable = false)
    public Instant startedAt = Instant.now();

    public Instant finishedAt;

    @Column(nullable = false)
    public boolean verified;

    @Column(nullable = false)
    public int awardedXp;

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
