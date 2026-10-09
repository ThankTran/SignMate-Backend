package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "call_reports")
public class CallReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    public CallSession call;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_user_id")
    public AppUser reportedUser;

    @Column(nullable = false, length = 1000)
    public String reason;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public CallSession getCall() {
        return (CallSession) org.hibernate.Hibernate.unproxy(call);
    }

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
