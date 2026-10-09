package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@org.hibernate.annotations.DynamicUpdate
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @Column(nullable = false, unique = true, length = 128)
    public String firebaseUid;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(length = 320)
    public String loginEmail;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(length = 100)
    public String passwordHash;

    @Column(nullable = false)
    public boolean onboardingComplete;

    @Column(nullable = false, length = 100)
    public String name;

    @Column(length = 320)
    public String email;

    @Column(nullable = false, length = 500)
    public String bio = "";

    @Column(nullable = false, length = 20)
    public String userType = "hearing";

    @Column(nullable = false, length = 20)
    public String profilePrivacy = "public";

    @Column(nullable = false, length = 20)
    public String friendListPrivacy = "friends";

    @Column(nullable = false, length = 20)
    public String statsPrivacy = "public";

    @Column(nullable = false)
    public int xp;

    @Column(nullable = false, length = 20)
    public String curriculumLevel = "Cơ bản";

    @Column(nullable = false)
    public boolean hasSetLevel;

    @Column(nullable = false)
    public int hearts = 5;

    @Column(nullable = false)
    public java.time.Instant heartsUpdatedAt = java.time.Instant.now();

    @Column(nullable = false)
    public int streak;

    @Column(nullable = false)
    public int bestStreak;

    public LocalDate lastActiveDate;

    @org.hibernate.annotations.OptimisticLock(excluded = true)
    public Instant lastSeenAt;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    @Version
    public long version;
}
