package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "call_signals")
public class CallSignal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    public CallSession call;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @Column(nullable = false, length = 20)
    public String type;

    @Column(nullable = false, columnDefinition = "text")
    public String payload;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public CallSession getCall() {
        return (CallSession) org.hibernate.Hibernate.unproxy(call);
    }

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
