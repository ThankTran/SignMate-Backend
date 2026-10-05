package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "lessons")
public class Lesson {

    @Id
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "chapter_id")
    public Chapter chapter;

    @Column(nullable = false, length = 150)
    public String title;

    @Column(nullable = false, length = 40)
    public String icon;

    public double x;
    public double y;
    public int position;

    @Column(nullable = false)
    public boolean published;

    @Column(nullable = false)
    public int contentVersion = 2;

    public Chapter getChapter() {
        return (Chapter) org.hibernate.Hibernate.unproxy(chapter);
    }
}
