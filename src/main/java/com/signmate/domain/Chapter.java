package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "chapters")
public class Chapter {

    @Id
    public Long id;

    @Column(nullable = false, length = 150)
    public String title;

    @Column(nullable = false, length = 500)
    public String description;

    @Column(name = "header_x")
    public double headerX;

    @Column(name = "header_y")
    public double headerY;

    @Column(name = "quiz_x")
    public double quizX;

    @Column(name = "quiz_y")
    public double quizY;
}
