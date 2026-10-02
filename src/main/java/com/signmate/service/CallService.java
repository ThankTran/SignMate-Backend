package com.signmate.service;

import com.signmate.api.*;
import com.signmate.domain.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CallService {
    public static final List<String> TOPICS=List.of("Gia đình","Công việc","Du lịch","Sở thích cá nhân","Văn hóa & Nghệ thuật","Công nghệ","Giáo dục");
    private final OrmStore db; private final UserService users; private final SocialService social;
    public CallService(OrmStore db,UserService users,SocialService social) {this.db=db;this.users=users;this.social=social;}
    private void topic(String topic) {
        if(!TOPICS.contains(topic)) throw ApiException.badRequest("Choose a supported topic");
    }
    private CallSession owned(UUID id,AppUser me) {
        CallSession c=db.lock(CallSession.class,id);
        if(!c.getCaller().id.equals(me.id)&&!c.getCallee().id.equals(me.id)) throw ApiException.missing("Call");
        expire(c); return c;
    }
    private void expire(CallSession c) {
        if(c.status.equals("invited")&&c.createdAt.isBefore(Instant.now().minusSeconds(120))) {
            c.status="missed";c.endedAt=Instant.now();
        }
    }
    private boolean busy(AppUser u) {
        return db.count("select count(c) from CallSession c where (c.caller=:u or c.callee=:u) and (c.status='active' or (c.status='invited' and c.createdAt>:expiry))",
            Map.of("u",u,"expiry",Instant.now().minusSeconds(120)))>0;
    }
    private CallSession create(AppUser a,AppUser b,String topic) {
        if(social.blocked(a,b))throw ApiException.forbidden("USER_BLOCKED","Cannot call this user");
        if(a.id.equals(b.id)) throw ApiException.conflict("Cannot call yourself");
        if(busy(a)||busy(b)) throw ApiException.conflict("CALL_BUSY","One participant already has an active call or invitation");
        CallSession c=new CallSession();c.caller=a;c.callee=b;c.topic=topic;db.save(c);return c;
    }
    public Map<String,Object> invite(Requests.CallInvite request) {
        db.lock(MatchLock.class,1L); AppUser me=users.current();topic(request.topic());
        AppUser partner=db.get(AppUser.class,request.partnerId());
        if(!social.areFriends(me,partner)) throw ApiException.forbidden("NOT_FRIENDS","Direct invitations require an accepted friendship");
        CallSession c=create(me,partner,request.topic());
        users.notify(partner,"call-invite",me.name+" mời bạn luyện tập chủ đề "+request.topic()+".");
        return view(c,me);
    }
    public List<Map<String,Object>> history(boolean invitations) {
        AppUser me=users.current();
        List<CallSession> list=db.list(CallSession.class,
            "select c from CallSession c where (c.caller=:u or c.callee=:u) order by c.createdAt desc",Map.of("u",me),100);
        list.forEach(this::expire);
        return list.stream().filter(c->!invitations||c.status.equals("invited")).map(c->view(c,me)).toList();
    }
    public Map<String,Object> get(UUID id) { AppUser me=users.current();return view(owned(id,me),me); }
    public Map<String,Object> decide(UUID id,Requests.Decision request) {
        AppUser me=users.current();CallSession c=owned(id,me);
        if(!c.getCallee().id.equals(me.id)) throw ApiException.forbidden("Only the invited participant can accept or reject");
        if(!c.status.equals("invited")) throw ApiException.conflict("CALL_NOT_PENDING","Invitation is no longer pending");
        if(request.action().equals("accept")) {c.status="active";c.startedAt=Instant.now();}
        else {c.status="rejected";c.endedAt=Instant.now();}
        return view(c,me);
    }
    public Map<String,Object> end(UUID id) {
        AppUser me=users.current();CallSession c=owned(id,me);
        if(c.endedAt==null) {c.status=c.startedAt==null?"cancelled":"ended";c.endedAt=Instant.now();}
        return view(c,me);
    }
    public Map<String,Object> review(UUID id,Requests.Review request) {
        AppUser me=users.current();CallSession c=owned(id,me);
        if(!c.status.equals("ended")||c.startedAt==null) throw ApiException.conflict("Only completed calls can be reviewed");
        CallReview r=db.one(CallReview.class,"select r from CallReview r where r.call=:c and r.user=:u",Map.of("c",c,"u",me)).orElse(null);
        boolean isNew=r==null;
        if(isNew) {r=new CallReview();r.call=c;r.user=me;}
        r.rating=request.rating();r.comment=request.comment().trim();
        if(isNew) db.save(r);
        return Map.of("id",r.id,"rating",r.rating,"comment",r.comment);
    }
    public Map<String,Object> report(UUID id,Requests.Report request) {
        AppUser me=users.current();CallSession c=owned(id,me);
        CallReport r=new CallReport();r.call=c;r.user=me;r.reason=request.reason().trim();db.save(r);
        return Map.of("id",r.id,"status","received");
    }
    private void active(CallSession c) {if(!c.status.equals("active")) throw ApiException.conflict("CALL_NOT_ACTIVE","Call must be active");}
    public Map<String,Object> signal(UUID id,Requests.Signal request) {
        AppUser me=users.current();CallSession c=owned(id,me);active(c);
        if(request.type().equals("offer")&&!c.getCaller().id.equals(me.id)) throw ApiException.forbidden("Caller creates the offer");
        if(request.type().equals("answer")&&!c.getCallee().id.equals(me.id)) throw ApiException.forbidden("Callee creates the answer");
        long count=db.count("select count(s) from CallSignal s where s.call=:c",Map.of("c",c));
        if(count>=2000) throw ApiException.conflict("Signal limit reached for this call");
        CallSignal s=new CallSignal();s.call=c;s.user=me;s.type=request.type();s.payload=request.payload();db.save(s);
        return Map.of("id",s.id);
    }
    public List<Map<String,Object>> signals(UUID id,long after) {
        AppUser me=users.current();CallSession c=owned(id,me);
        return db.list(CallSignal.class,"select s from CallSignal s where s.call=:c and s.user<>:u and s.id>:after order by s.id",
            Map.of("c",c,"u",me,"after",Math.max(0,after)),100).stream()
            .map(s->Map.<String,Object>of("id",s.id,"type",s.type,"payload",s.payload,"createdAt",s.createdAt)).toList();
    }
    public Map<String,Object> chat(UUID id,Requests.Chat request) {
        AppUser me=users.current();CallSession c=owned(id,me);active(c);
        if(db.count("select count(m) from ChatMessage m where m.call=:c",Map.of("c",c))>=2000)
            throw ApiException.conflict("Message limit reached for this call");
        ChatMessage m=new ChatMessage();m.call=c;m.user=me;m.text=request.text().trim();db.save(m);return message(m,me);
    }
    public List<Map<String,Object>> messages(UUID id,long after) {
        AppUser me=users.current();CallSession c=owned(id,me);
        return db.list(ChatMessage.class,"select m from ChatMessage m where m.call=:c and m.id>:after order by m.id",
            Map.of("c",c,"after",Math.max(0,after)),100).stream().map(m->message(m,me)).toList();
    }
    private Map<String,Object> message(ChatMessage m,AppUser me) {
        return Map.of("id",m.id,"text",m.text,"senderId",m.getUser().id,"sender",m.getUser().name,"isMe",m.getUser().id.equals(me.id),"createdAt",m.createdAt);
    }
    public Map<String,Object> match(Requests.Match request) {
        // A database row lock serializes pairing across multiple backend instances.
        db.lock(MatchLock.class,1L);AppUser me=users.current();topic(request.topic());
        MatchTicket ticket=db.one(MatchTicket.class,"select t from MatchTicket t where t.user=:u",Map.of("u",me)).orElse(null);
        if(ticket!=null && ticket.getCall()!=null) {
            expire(ticket.getCall());
            if(Set.of("invited","active").contains(ticket.getCall().status)) return Map.of("status","matched","call",view(ticket.getCall(),me));
            ticket.call=null;
        }
        if(busy(me)) throw ApiException.conflict("CALL_BUSY","End the current call before joining matchmaking");
        boolean isNew=ticket==null;
        if(isNew) {ticket=new MatchTicket();ticket.user=me;}
        ticket.topic=request.topic();ticket.expiresAt=Instant.now().plusSeconds(45);
        if(isNew) db.save(ticket);
        List<MatchTicket> candidates=db.list(MatchTicket.class,
            "select t from MatchTicket t where t.user<>:u and t.topic=:topic and t.call is null and t.expiresAt>:now order by t.expiresAt",
            Map.of("u",me,"topic",request.topic(),"now",Instant.now()),100);
        for(MatchTicket partner:candidates) {
            if(social.blocked(me,partner.getUser()))continue;
            if(busy(partner.getUser())) continue;
            CallSession call=create(partner.getUser(),me,request.topic());ticket.call=call;partner.call=call;
            return Map.of("status","matched","call",view(call,me));
        }
        return Map.of("status","waiting","expiresAt",ticket.expiresAt);
    }
    public void cancelMatch() {
        db.lock(MatchLock.class,1L);AppUser me=users.current();
        MatchTicket ticket=db.one(MatchTicket.class,"select t from MatchTicket t where t.user=:u",Map.of("u",me)).orElse(null);
        if(ticket!=null) {
            if(ticket.getCall()!=null) {
                CallSession c=db.lock(CallSession.class,ticket.getCall().id);
                if(c.status.equals("invited")) {c.status="cancelled";c.endedAt=Instant.now();}
            }
            db.remove(ticket);
        }
    }
    private Map<String,Object> view(CallSession c,AppUser me) {
        AppUser partner=c.getCaller().id.equals(me.id)?c.getCallee():c.getCaller();
        Map<String,Object> r=new LinkedHashMap<>();r.put("id",c.id);r.put("status",c.status);r.put("topic",c.topic);
        r.put("partner",users.publicCard(partner));r.put("name",partner.name);r.put("avatar",partner.name.substring(0,1));
        r.put("direction",c.getCaller().id.equals(me.id)?"outgoing":"incoming");r.put("role",c.getCaller().id.equals(me.id)?"caller":"callee");
        r.put("createdAt",c.createdAt);r.put("startedAt",c.startedAt);r.put("endedAt",c.endedAt);
        r.put("wasConnected",c.startedAt!=null);r.put("isFriend",social.areFriends(me,partner));
        long seconds=c.startedAt==null?0:Math.max(0,Duration.between(c.startedAt,c.endedAt==null?Instant.now():c.endedAt).getSeconds());
        r.put("durationSeconds",seconds);r.put("duration",seconds/60+" phút");return r;
    }
}
