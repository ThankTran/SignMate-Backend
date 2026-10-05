package com.signmate.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "match_lock")
public class MatchLock {

    @Id
    public Long id;
}
