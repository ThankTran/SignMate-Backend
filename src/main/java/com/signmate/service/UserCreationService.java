package com.signmate.service;

import com.signmate.domain.AppUser;
import com.signmate.repository.UserRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Deprecated
public class UserCreationService {

    private final UserRepository users;

    public UserCreationService(UserRepository users) {
        this.users = users;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UUID create(String uid, String name, String email) {
        AppUser user = new AppUser();

        user.firebaseUid = uid;
        user.name = UserService.cleanName(name);
        user.email = email;

        return users.saveAndFlush(user).id;
    }
}
