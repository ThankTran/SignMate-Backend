package com.signmate.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.api.*;
import com.signmate.domain.*;
import com.signmate.repository.LessonRepository;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LearningService {
    private final OrmStore db;
    private final UserService users;
    private final LessonRepository lessons;
    private final ObjectMapper json;
    public LearningService(OrmStore db, UserService users, LessonRepository lessons, ObjectMapper json) {
        this.db=db; this.users=users; this.lessons=lessons; this.json=json;
    }
    private List<Question> questions(Lesson lesson) {
        return db.list(Question.class,"select q from Question q where q.lesson=:lesson order by q.position",
            Map.of("lesson",lesson),100);
    }
    private LessonProgress progress(AppUser user, Lesson lesson) {
        return db.one(LessonProgress.class,"select p from LessonProgress p where p.user=:user and p.lesson=:lesson",
            Map.of("user",user,"lesson",lesson)).orElse(null);
    }
    private boolean completed(AppUser user, Lesson lesson) {
        LessonProgress p=progress(user,lesson); return p != null && p.completed;
    }
    private void requireUnlocked(AppUser user, Lesson lesson) {
        Lesson previous = lessons.findById(lesson.id-1).orElse(null);
        if(previous != null && !completed(user,previous)) throw ApiException.forbidden("LESSON_LOCKED","Complete the previous lesson first");
    }
    public List<Map<String,Object>> learningPath() {
        AppUser user=users.current();
        List<Chapter> chapters=db.list(Chapter.class,"select c from Chapter c order by c.id",Map.of(),100);
        return chapters.stream().map(c -> {
            List<Lesson> list=db.list(Lesson.class,"select l from Lesson l where l.chapter=:c order by l.position",Map.of("c",c),100);
            long done=list.stream().filter(l->completed(user,l)).count();
            List<Map<String,Object>> cards=list.stream().map(l-> {
                boolean unlocked=l.id==1 || lessons.findById(l.id-1).map(p->completed(user,p)).orElse(true);
                return Map.<String,Object>of("id",l.id,"title",l.title,"icon",l.icon,"x",l.x,"y",l.y,
                    "status",completed(user,l)?"completed":unlocked?"active":"locked");
            }).toList();
            int quizScore=db.one(Integer.class,"select max(q.score) from QuizAttempt q where q.user=:u and q.chapter=:c",
                Map.of("u",user,"c",c)).orElse(0);
            return Map.<String,Object>of("id",c.id,"tag","Chương "+c.id,"title",c.title,"desc",c.description,
                "done",done,"total",list.size(),"status",!list.isEmpty()&&done==list.size()?"completed":cards.stream()
                    .anyMatch(l->"active".equals(l.get("status")))?"active":"locked",
                "header",Map.of("x",c.headerX,"y",c.headerY),"lessons",cards,
                "quiz",Map.of("x",c.quizX,"y",c.quizY,"status",quizScore>=70?"completed":!list.isEmpty()&&done==list.size()?"unlocked":"locked","score",quizScore));
        }).toList();
    }
    public Map<String,Object> lesson(long id) {
        AppUser user=users.current(); Lesson l=lessons.findById(id).orElseThrow(()->ApiException.missing("Lesson"));
        requireUnlocked(user,l);
        return Map.of("id",l.id,"title",l.title,"chapterId",l.getChapter().id,"maxHearts",5,
            "questions",questions(l).stream().map(q->question(q,false)).toList());
    }
    private Map<String,Object> question(Question q, boolean quiz) {
        try {
            return Map.of("id",quiz?q.id:q.position,"title",q.title,"target",q.title,
                "videoUrl",q.videoUrl,"thumbLabel","Ký hiệu: "+q.title,
                "options",json.readValue(q.optionsJson,new TypeReference<List<Map<String,Object>>>(){}));
        } catch(Exception e) { throw new IllegalStateException("Invalid question seed data",e); }
    }
    private LessonAttempt attempt(AppUser user, Lesson lesson, String key, boolean create) {
        Optional<LessonAttempt> found=db.one(LessonAttempt.class,
            "select a from LessonAttempt a where a.user=:u and a.lesson=:l and a.sessionKey=:key",
            Map.of("u",user,"l",lesson,"key",key));
        if(found.isPresent()) return found.get();
        if(!create) throw ApiException.missing("Lesson attempt");
        LessonAttempt a=new LessonAttempt(); a.user=user; a.lesson=lesson; a.sessionKey=key;
        return db.save(a);
    }
    public Map<String,Object> check(Requests.CheckAnswer request) {
        AppUser user=users.current(); Lesson lesson=db.get(Lesson.class,request.lessonId());
        requireUnlocked(user,lesson);
        Question q=db.one(Question.class,"select q from Question q where q.lesson=:l and q.position=:position",
            Map.of("l",lesson,"position",request.questionId().intValue())).orElseThrow(()->ApiException.missing("Question"));
        LessonAttempt a=attempt(user,lesson,request.userSessionId(),true);
        Answer previous=db.one(Answer.class,"select r from Answer r where r.attempt=:a and r.question=:q",
            Map.of("a",a,"q",q)).orElse(null);
        if(previous != null) {
            if(!previous.selectedOption.equals(request.selectedOptionId())) throw ApiException.conflict("ALREADY_ANSWERED","Question already answered; start a new session to retry");
            return answerResponse(previous,a);
        }
        if(a.finishedAt!=null || a.hearts<=0) throw ApiException.conflict("ATTEMPT_CLOSED","Attempt is closed");
        Answer answer=new Answer(); answer.attempt=a; answer.question=q; answer.selectedOption=request.selectedOptionId();
        answer.correct=q.correctOption.equals(request.selectedOptionId()); db.save(answer);
        if(!answer.correct) a.hearts--;
        return answerResponse(answer,a);
    }
    private Map<String,Object> answerResponse(Answer r, LessonAttempt a) {
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("correct",r.correct); result.put("explanation",r.getQuestion().explanation);
        result.put("correctOptionId",r.getQuestion().correctOption); result.put("aiAccuracy",null);
        result.put("xpEarned",0); result.put("pendingXp",r.correct?10:0); result.put("hearts",a.hearts);
        return result;
    }
    public Map<String,Object> finish(Requests.FinishLesson request) {
        AppUser user=users.currentForUpdate(); Lesson lesson=db.get(Lesson.class,request.lessonId());
        LessonAttempt a=attempt(user,lesson,request.userSessionId(),false);
        if(a.finishedAt==null) {
            List<Answer> answers=db.list(Answer.class,"select r from Answer r where r.attempt=:a",Map.of("a",a),100);
            int total=questions(lesson).size();
            if(answers.size()!=total && a.hearts>0) throw ApiException.conflict("ATTEMPT_INCOMPLETE","Answer all questions before finishing");
            long correct=answers.stream().filter(r->r.correct).count();
            a.score=(int)Math.round(correct*100.0/total); a.finishedAt=Instant.now();
            LessonProgress p=progress(user,lesson);
            if(p==null) { p=new LessonProgress(); p.user=user; p.lesson=lesson; db.save(p); }
            p.bestScore=Math.max(p.bestScore,a.score);
            if(a.score>=70) {
                p.completed=true;
                if(!p.xpAwarded) { a.awardedXp=(int)correct*10+50; p.xpAwarded=true; users.award(user,a.awardedXp,"lesson"); }
            }
        }
        return summary(a);
    }
    private Map<String,Object> summary(LessonAttempt a) {
        long seconds=Math.max(0,Duration.between(a.startedAt,a.finishedAt).getSeconds());
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("attemptId",a.id); result.put("label","BÀI HỌC "+a.getLesson().id+" · CHƯƠNG "+a.getLesson().getChapter().id);
        result.put("title",a.getLesson().title); result.put("score",a.score); result.put("passed",a.score>=70);
        result.put("xp",a.awardedXp); result.put("level",1+a.getUser().xp/1000);
        LessonProgress saved=progress(a.getUser(),a.getLesson());
        result.put("xpPreviouslyAwarded",a.awardedXp==0&&saved!=null&&saved.xpAwarded);
        result.put("durationSeconds",seconds);
        result.put("time",String.format("%02d:%02d",seconds/60,seconds%60)); result.put("timeUnit","phút");
        result.put("timeNote",""); result.put("nextLesson",lessons.findById(a.getLesson().id+1).map(l->l.title).orElse("Đã hoàn thành lộ trình"));
        result.put("breakdown",List.of(Map.of("label",a.getLesson().title,"pct",a.score)));
        return result;
    }
    private List<Question> quizQuestions(AppUser user, Chapter chapter) {
        List<Lesson> list=db.list(Lesson.class,"select l from Lesson l where l.chapter=:c",Map.of("c",chapter),100);
        if(list.isEmpty() || !list.stream().allMatch(l->completed(user,l)))
            throw ApiException.forbidden("QUIZ_LOCKED","Complete every lesson in this chapter to unlock the quiz");
        return db.list(Question.class,"select q from Question q where q.lesson.chapter=:c order by q.lesson.position,q.position",
            Map.of("c",chapter),100);
    }
    public Map<String,Object> quiz(long id) {
        AppUser user=users.current(); Chapter c=db.get(Chapter.class,id);
        return Map.of("chapterId",id,"title",c.title,"questions",quizQuestions(user,c).stream().map(q->question(q,true)).toList());
    }
    public Map<String,Object> checkQuiz(long id, Requests.QuizAnswer request) {
        AppUser user=users.current(); Chapter chapter=db.get(Chapter.class,id);
        Question question=quizQuestions(user,chapter).stream()
            .filter(q->Objects.equals(q.id,request.questionId())).findFirst()
            .orElseThrow(()->ApiException.missing("Quiz question"));
        return Map.of("correct",question.correctOption.equals(request.selectedOptionId()),
            "correctOptionId",question.correctOption);
    }
    public Map<String,Object> submitQuiz(long id, Requests.QuizSubmission request) {
        AppUser user=users.currentForUpdate(); Chapter c=db.get(Chapter.class,id);
        QuizAttempt old=db.one(QuizAttempt.class,"select a from QuizAttempt a where a.user=:u and a.chapter=:c and a.sessionKey=:key",
            Map.of("u",user,"c",c,"key",request.userSessionId())).orElse(null);
        if(old!=null) return quizResult(old);
        List<Question> list=quizQuestions(user,c);
        Set<Long> ids=new HashSet<>(list.stream().map(q->q.id).toList());
        if(!ids.containsAll(request.answers().keySet())) throw ApiException.conflict("INVALID_QUESTION_SET","Submit only questions supplied by this chapter quiz");
        QuizAttempt a=new QuizAttempt(); a.user=user; a.chapter=c; a.sessionKey=request.userSessionId();
        a.totalQuestions=list.size(); a.correctCount=(int)list.stream().filter(q->q.correctOption.equals(request.answers().get(q.id))).count();
        a.score=(int)Math.round(a.correctCount*100.0/a.totalQuestions);
        try {
            a.reviewJson=json.writeValueAsString(list.stream().map(q->Map.of("id",q.id,
                "title",q.title,"correct",q.correctOption.equals(request.answers().get(q.id)),
                "selectedOptionId",request.answers().getOrDefault(q.id,""),"correctOptionId",q.correctOption)).toList());
        } catch(Exception e) {throw new IllegalStateException("Cannot serialize quiz review",e);}
        boolean awarded=db.count("select count(a) from QuizAttempt a where a.user=:u and a.chapter=:c and a.awardedXp>0",Map.of("u",user,"c",c))>0;
        a.awardedXp=a.score>=70&&!awarded?100:0; users.award(user,a.awardedXp,"quiz"); db.save(a);
        return quizResult(a);
    }
    public Map<String,Object> latestQuiz(long id) {
        AppUser user=users.current();
        QuizAttempt a=db.one(QuizAttempt.class,"select a from QuizAttempt a where a.user=:u and a.chapter.id=:id order by a.createdAt desc",
            Map.of("u",user,"id",id)).orElseThrow(()->ApiException.missing("Quiz result"));
        return quizResult(a);
    }
    private Map<String,Object> quizResult(QuizAttempt a) {
        try {
            return Map.of("id",a.id,"chapterId",a.getChapter().id,"score",a.score,"passed",a.score>=70,
                "correctCount",a.correctCount,"totalQuestions",a.totalQuestions,"xp",a.awardedXp,
                "createdAt",a.createdAt,"review",json.readValue(a.reviewJson,new TypeReference<List<Map<String,Object>>>(){}),
                "questions",db.list(Question.class,"select q from Question q where q.lesson.chapter=:c order by q.lesson.position,q.position",Map.of("c",a.getChapter()),100).stream().map(q->question(q,true)).toList());
        } catch(Exception e) {throw new IllegalStateException("Cannot read quiz review",e);}
    }
}
