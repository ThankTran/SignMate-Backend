package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "call_sessions")
public class CallSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "caller_id")
    public AppUser caller;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "callee_id")
    public AppUser callee;

    @Column(nullable = false, length = 20)
    public String status = "invited";

    @Column(nullable = false, length = 150)
    public String topic;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public Instant startedAt;
    public Instant endedAt;
    public Instant lastPingAt;
    public Instant callerPingAt;
    public Instant calleePingAt;

    @Column(nullable = false, length = 1000)
    public String commonTopics = "[]";

    public AppUser getCaller() {
        return (AppUser) org.hibernate.Hibernate.unproxy(caller);
    }

    public AppUser getCallee() {
        return (AppUser) org.hibernate.Hibernate.unproxy(callee);
    }
}
