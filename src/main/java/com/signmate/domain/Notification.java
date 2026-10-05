package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @Column(nullable = false, length = 40)
    public String type;

    @Column(nullable = false, length = 500)
    public String message;

    public Instant readAt;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
