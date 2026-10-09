package com.signmate.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "quiz_sessions",
    uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "chapter_id" })
)
public class QuizSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "chapter_id")
    public Chapter chapter;

    @Column(nullable = false)
    public Instant startedAt;

    @Column(nullable = false)
    public Instant deadline;
}
