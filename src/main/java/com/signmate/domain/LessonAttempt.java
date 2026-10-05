package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "lesson_attempts",
    uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "lesson_id", "session_key" })
)
public class LessonAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    public Lesson lesson;

    @Column(name = "session_key", nullable = false, length = 128)
    public String sessionKey;

    public int hearts = 5;

    @Column(nullable = false)
    public Instant startedAt = Instant.now();

    public Instant finishedAt;
    public int score;
    public int awardedXp;

    @Column(nullable = false)
    public int correctStreak;

    @Column(nullable = false)
    public boolean signsRecorded;

    @Column(nullable = false)
    public int contentVersion = 2;

    @Column(nullable = false, length = 20)
    public String xpReason = "FIRST";

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }

    public Lesson getLesson() {
        return (Lesson) org.hibernate.Hibernate.unproxy(lesson);
    }
}
