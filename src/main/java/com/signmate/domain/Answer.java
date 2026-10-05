package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "answers",
    uniqueConstraints = @UniqueConstraint(columnNames = { "attempt_id", "question_id" })
)
public class Answer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id")
    public LessonAttempt attempt;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id")
    public Question question;

    @Column(nullable = false, length = 1)
    public String selectedOption;

    public boolean correct;

    public LessonAttempt getAttempt() {
        return (LessonAttempt) org.hibernate.Hibernate.unproxy(attempt);
    }

    public Question getQuestion() {
        return (Question) org.hibernate.Hibernate.unproxy(question);
    }
}
