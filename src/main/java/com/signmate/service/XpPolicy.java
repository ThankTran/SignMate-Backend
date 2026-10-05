package com.signmate.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class XpPolicy {

    @Value("${app.xp.lesson-first-pass:50}")
    public int lessonFirstPass;

    @Value("${app.xp.per-correct:10}")
    public int perCorrect;

    @Value("${app.xp.replay-per-correct:2}")
    public int replayPerCorrect;

    @Value("${app.xp.replay-daily-cap:60}")
    public int replayDailyCap;

    @Value("${app.xp.practice-per-session:10}")
    public int practicePerSession;

    @Value("${app.xp.quiz-first-pass:100}")
    public int quizFirstPass;

    public int replay(int correct, long earnedToday) {
        return Math.max(
            0,
            Math.min(correct * replayPerCorrect, replayDailyCap - (int) earnedToday)
        );
    }
}
