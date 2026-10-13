package com.signmate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.domain.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class AppointmentIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired ObjectMapper json;
    AppUser sender, recipient, stranger;
    @BeforeEach void setup() {
        sender = user("schedule-sender"); recipient = user("schedule-recipient"); stranger = user("schedule-stranger");
        Friendship friendship = new Friendship();
        friendship.sender = sender; friendship.recipient = recipient; friendship.status = "accepted";
        friendship.pairKey = sender.id.toString().compareTo(recipient.id.toString()) < 0
            ? sender.id + ":" + recipient.id : recipient.id + ":" + sender.id;
        em.persist(friendship); em.flush();
    }
    AppUser user(String uid) {
        AppUser u = new AppUser(); u.firebaseUid = uid; u.name = uid; em.persist(u); return u;
    }
    String body(UUID partner, Instant when) throws Exception {
        return json.writeValueAsString(Map.of("partnerId", partner, "startsAt", when, "topic", "Luyện giao tiếp"));
    }
    String createAppointment() throws Exception {
        String response = mvc.perform(post("/api/appointments").with(jwt().jwt(j -> j.subject(sender.firebaseUid)))
            .contentType("application/json").content(body(recipient.id, Instant.now().plusSeconds(7200))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("pending"))
            .andReturn().getResponse().getContentAsString();
        em.flush(); em.clear();
        return json.readTree(response).get("id").asText();
    }
    @Test void invitationPersistsAndRecipientAcceptsWhileOutsidersCannot() throws Exception {
        String id = createAppointment();
        mvc.perform(get("/api/appointments").with(jwt().jwt(j -> j.subject(recipient.firebaseUid))))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id))
            .andExpect(jsonPath("$[0].incoming").value(true));
        mvc.perform(get("/api/appointments").with(jwt().jwt(j -> j.subject(stranger.firebaseUid))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(patch("/api/appointments/"+id).with(jwt().jwt(j -> j.subject(sender.firebaseUid)))
            .contentType("application/json").content("{\"action\":\"accept\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/appointments/"+id).with(jwt().jwt(j -> j.subject(recipient.firebaseUid)))
            .contentType("application/json").content("{\"action\":\"accept\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("accepted"));
        em.flush(); em.clear();
        mvc.perform(get("/api/appointments").with(jwt().jwt(j -> j.subject(sender.firebaseUid))))
            .andExpect(jsonPath("$[0].status").value("accepted"));
        assertThat(em.createQuery("select count(n) from Notification n where n.type like 'schedule-%'", Long.class).getSingleResult()).isEqualTo(2);
    }
    @Test void rejectsPastNonFriendsAndOverlapsAndDeclineReleasesSlot() throws Exception {
        mvc.perform(post("/api/appointments").with(jwt().jwt(j -> j.subject(sender.firebaseUid)))
            .contentType("application/json").content(body(recipient.id, Instant.now().minusSeconds(60))))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/appointments").with(jwt().jwt(j -> j.subject(sender.firebaseUid)))
            .contentType("application/json").content(body(stranger.id, Instant.now().plusSeconds(7200))))
            .andExpect(status().isForbidden());
        String id = createAppointment();
        mvc.perform(post("/api/appointments").with(jwt().jwt(j -> j.subject(recipient.firebaseUid)))
            .contentType("application/json").content(body(sender.id, Instant.now().plusSeconds(7300))))
            .andExpect(status().isConflict());
        mvc.perform(patch("/api/appointments/"+id).with(jwt().jwt(j -> j.subject(recipient.firebaseUid)))
            .contentType("application/json").content("{\"action\":\"decline\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/appointments").with(jwt().jwt(j -> j.subject(sender.firebaseUid))))
            .andExpect(jsonPath("$.length()").value(0));
        createAppointment();
    }
}
