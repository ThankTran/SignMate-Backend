package com.signmate.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "practice_appointments")
public class PracticeAppointment {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    public UUID id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) @JoinColumn(name = "sender_id")
    public AppUser sender;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) @JoinColumn(name = "recipient_id")
    public AppUser recipient;
    @Column(nullable = false)
    public Instant startsAt;
    @Column(nullable = false, length = 150)
    public String topic;
    @Column(nullable = false, length = 20)
    public String status = "pending";
    @Column(nullable = false)
    public Instant createdAt = Instant.now();
}
