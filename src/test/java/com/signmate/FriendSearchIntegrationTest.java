package com.signmate;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.signmate.domain.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class FriendSearchIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    private AppUser user(String uid, String name) {
        AppUser u = new AppUser(); u.firebaseUid = uid; u.name = name; em.persist(u); return u;
    }
    @Test void searchesDuplicateNamesAndUniqueIdsWithoutBypassingPrivacyOrBlocks() throws Exception {
        AppUser me = user("search-owner", "Owner");
        AppUser a = user("search-a", "Nguyễn Minh SearchFixture");
        user("search-b", "Nguyễn Minh SearchFixture");
        em.flush();
        mvc.perform(get("/api/users/search").param("q", "Minh SearchFixture")
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/users/search").param("q", a.id.toString().toUpperCase())
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(a.id.toString()));
        mvc.perform(get("/api/users/search").param("q", a.id.toString().substring(0, 12))
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(a.id.toString()));
        a.profilePrivacy = "private"; em.flush();
        mvc.perform(get("/api/users/search").param("q", a.id.toString())
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(jsonPath("$.length()").value(0));
        a.profilePrivacy = "public";
        UserBlock block = new UserBlock(); block.blocker = a; block.blocked = me; em.persist(block); em.flush();
        mvc.perform(get("/api/users/search").param("q", a.id.toString())
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/users/search").param("q", me.id.toString())
            .with(jwt().jwt(j -> j.subject(me.firebaseUid))))
            .andExpect(jsonPath("$.length()").value(0));
    }
}
