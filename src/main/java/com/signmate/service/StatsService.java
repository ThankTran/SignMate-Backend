package com.signmate.service;

import com.signmate.domain.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StatsService {
    private final OrmStore db;
    private final UserService users;
    private final LearningService learning;
    public StatsService(OrmStore db,UserService users,LearningService learning) { this.db=db;this.users=users;this.learning=learning; }
    private Instant startOfWeek() { return LocalDate.now(users.zone()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(users.zone()).toInstant(); }
    private long xpSince(AppUser user,Instant start) {
        return db.one(Long.class,"select sum(e.amount) from XpEvent e where e.user=:u and e.createdAt>=:start",Map.of("u",user,"start",start)).orElse(0L);
    }
    public Map<String,Object> stats() {
        AppUser me=users.current();
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("level",me.xp<1000?"Cơ bản":me.xp<5000?"Trung cấp":"Nâng cao");
        result.put("nextLevel",me.xp<1000?"Trung cấp":"Nâng cao"); result.put("xp",me.xp);
        result.put("xpTarget",(me.xp/1000+1)*1000); result.put("streak",users.streak(me)); result.put("bestStreak",me.bestStreak);
        result.put("lessonsLearned",db.count("select count(p) from LessonProgress p where p.user=:u and p.completed=true",Map.of("u",me)));
        result.put("rank",db.count("select count(u) from AppUser u where u.statsPrivacy='public' and u.xp>:xp",Map.of("xp",me.xp))+1);
        result.put("xpToday",xpSince(me,LocalDate.now(users.zone()).atStartOfDay(users.zone()).toInstant()));
        result.put("weeklyXp",xpSince(me,startOfWeek())); result.put("chapters",learning.learningPath());
        LocalDate monday=LocalDate.now(users.zone()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<XpEvent> events=db.list(XpEvent.class,"select e from XpEvent e where e.user=:u and e.createdAt>=:start",Map.of("u",me,"start",startOfWeek()),10000);
        List<Map<String,Object>> activity=new ArrayList<>();
        for(int i=0;i<7;i++) {
            LocalDate day=monday.plusDays(i);
            long xp=events.stream().filter(e->e.createdAt.atZone(users.zone()).toLocalDate().equals(day)).mapToLong(e->e.amount).sum();
            activity.add(Map.of("day",i==6?"CN":"T"+(i+2),"date",day,"xp",xp));
        }
        result.put("weeklyActivity",activity); return result;
    }
    public Map<String,Object> leaderboard(String scope,int limit) {
        AppUser me=users.current();
        if(!Set.of("all","level").contains(scope)) throw com.signmate.api.ApiException.conflict("Scope must be all or level");
        if(limit<1||limit>100) throw com.signmate.api.ApiException.conflict("Limit must be 1..100");
        String levelClause=scope.equals("level")?" and u.xp>=:low and u.xp<:high":"";
        Map<String,Object> params=new HashMap<>(); params.put("start",startOfWeek());
        if(scope.equals("level")) { params.put("low",me.xp/1000*1000); params.put("high",(me.xp/1000+1)*1000); }
        // Aggregate in the database; never load all users or their events to compute the ranking.
        List<Object[]> rows=db.list(Object[].class,
            "select u, coalesce(sum(e.amount),0) from AppUser u left join XpEvent e on e.user=u and e.createdAt>=:start where u.statsPrivacy='public'"+levelClause+
            " group by u order by coalesce(sum(e.amount),0) desc,u.xp desc,u.id",params,limit);
        List<Map<String,Object>> entries=new ArrayList<>(); int rank=1;
        for(Object[] row:rows) {
            AppUser u=(AppUser)org.hibernate.Hibernate.unproxy(row[0]); Map<String,Object> entry=new LinkedHashMap<>(users.publicCard(u));
            entry.put("rank",rank++); entry.put("weeklyXp",row[1]); entry.put("totalXp",u.xp); entry.put("isMe",u.id.equals(me.id));
            entries.add(entry);
        }
        return Map.of("scope",scope,"weekStart",startOfWeek(),"entries",entries,"currentUser",users.publicCard(me));
    }
    public Map<String,Object> dashboard() {
        Map<String,Object> stats=stats(); return Map.of("user",users.me(),"stats",stats,"chapters",stats.get("chapters"));
    }
}
