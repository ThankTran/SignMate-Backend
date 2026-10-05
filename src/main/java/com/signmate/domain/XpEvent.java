package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "xp_events")
public class XpEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    public int amount;

    @Column(nullable = false, length = 40)
    public String source;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
