package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "quiz_attempts",
    uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "chapter_id", "session_key" })
)
public class QuizAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "chapter_id")
    public Chapter chapter;

    @Column(name = "session_key", nullable = false, length = 128)
    public String sessionKey;

    public int score;
    public int correctCount;
    public int totalQuestions;
    public int awardedXp;

    @Column(nullable = false, columnDefinition = "text")
    public String reviewJson = "[]";

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }

    public Chapter getChapter() {
        return (Chapter) org.hibernate.Hibernate.unproxy(chapter);
    }
}
