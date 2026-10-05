package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "chat_messages")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    public CallSession call;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    public AppUser user;

    @Column(nullable = false, length = 2000)
    public String text;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();

    public CallSession getCall() {
        return (CallSession) org.hibernate.Hibernate.unproxy(call);
    }

    public AppUser getUser() {
        return (AppUser) org.hibernate.Hibernate.unproxy(user);
    }
}
