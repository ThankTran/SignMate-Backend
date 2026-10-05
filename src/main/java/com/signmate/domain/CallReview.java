package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(
    name = "call_reviews",
    uniqueConstraints = @UniqueConstraint(columnNames = { "call_id", "user_id" })
)
public class CallReview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    public CallSession call;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    public int rating;

    @Column(nullable = false, length = 1000)
    public String comment;

    public CallSession getCall() {
        return (CallSession) org.hibernate.Hibernate.unproxy(call);
    }

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
