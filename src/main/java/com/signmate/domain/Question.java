package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "questions")
public class Question {

    @Id
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    public Lesson lesson;

    public int position;

    @Column(nullable = false, length = 150)
    public String title;

    @Column(nullable = false, length = 250)
    public String videoUrl;

    @Column(nullable = false, length = 500)
    public String explanation;

    @Column(nullable = false, length = 1)
    public String correctOption;

    @Column(nullable = false, columnDefinition = "text")
    public String optionsJson;

    @Column(nullable = false, length = 250)
    public String prompt = "Ký hiệu trong video có nghĩa là gì?";

    @Column(nullable = false, columnDefinition = "text")
    public String contentStatus = "";

    public Lesson getLesson() {
        return (Lesson) org.hibernate.Hibernate.unproxy(lesson);
    }
}
