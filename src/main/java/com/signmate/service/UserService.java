package com.signmate.service;
import com.signmate.domain.*;
import com.signmate.repository.UserRepository;
import com.signmate.api.Requests;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserService {
    private final UserRepository users;
    private final OrmStore store;
    private final ZoneId zone;
    public UserService(UserRepository users, OrmStore store, @Value("${app.zone}") String zone) {
        this.users = users; this.store = store; this.zone = ZoneId.of(zone);
    }
    public AppUser current() {
        Jwt jwt = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return users.lockByUid(jwt.getSubject())
            .map(u -> (AppUser) org.hibernate.Hibernate.unproxy(u)).orElseGet(() -> {
            AppUser user = new AppUser(); user.firebaseUid = jwt.getSubject();
            String name = jwt.getClaimAsString("name");
            user.name = name == null || name.isBlank() ? "Người học" : name.substring(0, Math.min(100,name.length()));
            user.email = jwt.getClaimAsString("email");
            return users.saveAndFlush(user);
        });
    }
    public Map<String,Object> me() { return profile(current()); }
    public Map<String,Object> update(Requests.Profile request) {
        AppUser u = current(); u.name = request.name().trim(); u.bio = request.bio().trim();
        u.userType = request.userType(); u.profilePrivacy = request.privacy().profile();
        u.friendListPrivacy = request.privacy().friendList(); u.statsPrivacy = request.privacy().stats();
        if(request.curriculumLevel()!=null)u.curriculumLevel=request.curriculumLevel();
        return profile(u);
    }
    public Map<String,Object> profile(AppUser u) {
        Map<String,Object> result = new LinkedHashMap<>(publicCard(u));
        result.put("bio", u.bio); result.put("userType", u.userType);
        result.put("email", u.email); result.put("firebaseUid", u.firebaseUid);
        result.put("privacy", Map.of("profile",u.profilePrivacy,"friendList",u.friendListPrivacy,"stats",u.statsPrivacy));
        return result;
    }
    public Map<String,Object> publicCard(AppUser u) {
        return Map.of("id",u.id,"name",u.name,"avatar",u.name.substring(0,1).toUpperCase(Locale.ROOT),
            "level",1 + u.xp/1000,"xp",u.xp,"curriculumLevel",u.curriculumLevel);
    }
    public void award(AppUser u, int amount, String source) {
        if(amount <= 0) return;
        u.xp += amount;
        LocalDate today = LocalDate.now(zone);
        if(!today.equals(u.lastActiveDate)) {
            u.streak = today.minusDays(1).equals(u.lastActiveDate) ? u.streak+1 : 1;
            u.bestStreak = Math.max(u.bestStreak,u.streak); u.lastActiveDate = today;
        }
        XpEvent event = new XpEvent(); event.user=u; event.amount=amount; event.source=source; store.save(event);
    }
    public int streak(AppUser u) {
        return u.lastActiveDate != null && !u.lastActiveDate.isBefore(LocalDate.now(zone).minusDays(1)) ? u.streak : 0;
    }
    public ZoneId zone() { return zone; }
    public void notify(AppUser u, String type, String message) {
        Notification n = new Notification(); n.user=u; n.type=type; n.message=message; store.save(n);
    }
}
