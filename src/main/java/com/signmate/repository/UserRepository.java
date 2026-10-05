package com.signmate.repository;

import com.signmate.domain.AppUser;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<AppUser, UUID> {
    Optional<AppUser> findByLoginEmail(String loginEmail);
    Optional<AppUser> findByFirebaseUid(String firebaseUid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.firebaseUid = :uid")
    Optional<AppUser> lockByUid(@Param("uid") String uid);
}
