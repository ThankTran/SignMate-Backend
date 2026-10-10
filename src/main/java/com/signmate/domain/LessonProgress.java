package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "lesson_progress",
    uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "lesson_id" })
)
public class LessonProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    public Lesson lesson;

    public int bestScore;
    public boolean completed;
    public boolean xpAwarded;
    public Instant theoryCompletedAt;

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }

    public Lesson getLesson() {
        return (Lesson) org.hibernate.Hibernate.unproxy(lesson);
    }
}
