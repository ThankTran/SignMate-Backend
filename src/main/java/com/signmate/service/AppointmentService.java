package com.signmate.service;

import com.signmate.api.*;
import com.signmate.domain.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AppointmentService {
    @PersistenceContext private EntityManager em;
    private final UserService users;
    private final SocialService social;
    public AppointmentService(UserService users, SocialService social) {
        this.users = users; this.social = social;
    }
    public List<Map<String, Object>> list() {
        AppUser me = users.current();
        return em.createQuery("select a from PracticeAppointment a join fetch a.sender join fetch a.recipient "
            + "where (a.sender=:me or a.recipient=:me) and a.status<>'declined' and a.startsAt>:now order by a.startsAt", PracticeAppointment.class)
            .setParameter("me", me).setParameter("now", Instant.now()).getResultList().stream()
            .filter(a -> !social.blocked(person(a.sender), person(a.recipient)))
            .map(a -> view(a, me)).toList();
    }
    private AppUser person(AppUser user) { return (AppUser) Hibernate.unproxy(user); }
    private void lockUsers(AppUser a, AppUser b) {
        // Consistent ordering serializes overlapping reservations for either participant.
        for (UUID id : java.util.stream.Stream.of(a.id, b.id).sorted().toList())
            em.find(AppUser.class, id, LockModeType.PESSIMISTIC_WRITE);
    }
    private void checkTime(AppUser user, Instant time, UUID exclude) {
        long conflicts = em.createQuery("select count(a) from PracticeAppointment a where "
            + "(a.sender=:u or a.recipient=:u) and a.status in ('pending','accepted') "
            + "and a.startsAt>:from and a.startsAt<:until and a.id<>:exclude", Long.class)
            .setParameter("u", user).setParameter("from", time.minusSeconds(1800))
            .setParameter("until", time.plusSeconds(1800))
            .setParameter("exclude", exclude == null ? new UUID(0, 0) : exclude).getSingleResult();
        if (conflicts > 0) throw ApiException.conflict("Thời gian đã có lịch hẹn. Hãy chọn cách nhau ít nhất 30 phút.");
    }
    public Map<String, Object> create(AppointmentController.Create request) {
        AppUser me = users.current(), other = em.find(AppUser.class, request.partnerId());
        if (other == null) throw ApiException.missing("User");
        if (me.id.equals(other.id)) throw ApiException.badRequest("Không thể hẹn lịch với chính mình.");
        lockUsers(me, other);
        if (!social.areFriends(me, other)) throw ApiException.forbidden("Chỉ có thể hẹn lịch với bạn bè.");
        if (!request.startsAt().isAfter(Instant.now())) throw ApiException.badRequest("Vui lòng chọn thời gian trong tương lai.");
        checkTime(me, request.startsAt(), null); checkTime(other, request.startsAt(), null);
        PracticeAppointment a = new PracticeAppointment();
        a.sender = me; a.recipient = other; a.startsAt = request.startsAt(); a.topic = request.topic().strip();
        em.persist(a);
        users.notify(other, "schedule-request", me.name + " đã gửi lời mời hẹn lịch luyện tập.");
        return view(a, me);
    }
    public Map<String, Object> decide(UUID id, String action) {
        AppUser me = users.current();
        PracticeAppointment a = em.find(PracticeAppointment.class, id);
        if (a == null) throw ApiException.missing("Appointment");
        AppUser sender = person(a.sender), recipient = person(a.recipient);
        if (!recipient.id.equals(me.id)) throw ApiException.forbidden("Chỉ người nhận được phản hồi lịch hẹn.");
        lockUsers(sender, recipient);
        em.refresh(a, LockModeType.PESSIMISTIC_WRITE);
        String next = action.equals("accept") ? "accepted" : "declined";
        if (a.status.equals(next)) return view(a, me);
        if (!a.status.equals("pending")) throw ApiException.conflict("Lời hẹn đã được xử lý.");
        if (action.equals("accept")) {
            if (!social.areFriends(sender, recipient)) throw ApiException.forbidden("Hai tài khoản không còn là bạn bè.");
            if (!a.startsAt.isAfter(Instant.now())) throw ApiException.conflict("Lịch hẹn đã qua.");
            checkTime(sender, a.startsAt, a.id); checkTime(recipient, a.startsAt, a.id);
        }
        a.status = next;
        users.notify(sender, "schedule-response", me.name + (action.equals("accept") ? " đã nhận lịch hẹn." : " đã từ chối lịch hẹn."));
        return view(a, me);
    }
    private Map<String, Object> view(PracticeAppointment a, AppUser me) {
        boolean incoming = person(a.recipient).id.equals(me.id);
        AppUser partner = person(incoming ? a.sender : a.recipient);
        return Map.of("id", a.id, "partnerId", partner.id, "partnerName", partner.name,
            "startsAt", a.startsAt, "topic", a.topic, "status", a.status, "incoming", incoming);
    }
}
