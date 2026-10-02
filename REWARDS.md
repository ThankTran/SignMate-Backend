# Learning rules

Postgres owns XP, hearts and session quotas. Configure values under `app.xp`, `app.hearts` and `app.practice` in `application.yml`.

- First passed lesson: 50 XP plus 10 per correct answer; passing is 70%.
- Replaying an already rewarded lesson: 2 per correct answer, capped at 60 XP per calendar day across lessons. Failed replays also count correct answers. Failed first attempts receive no XP.
- First passed chapter quiz: 100 XP. Repeated submissions with the same session key return the stored result without awarding again. New quiz attempts can earn the first-pass reward only once.
- Practice: at most five unique sessions started each calendar day, including abandoned sessions. Reusing the same session key does not consume another slot. Finishing a session awards 10 XP once. This rewards participation; AI accuracy remains null while `aiStatus=not_configured`.
- A completed learning/practice session touches the streak even if its award is zero. Calendar days use `app.zone`.
- Hearts are shared across lesson attempts. Incorrect answers consume one; one heart regenerates every 30 minutes up to five. Creating another attempt does not reset the balance. `NO_HEARTS` includes `nextHeartAt`.
- `xpPreview` is the current possible lesson award based on server answers, the passing threshold and remaining replay cap; only `finish` awards XP. `xpReason` is FIRST, REPLAY, CAPPED, or NOT_PASSED for a failed first attempt.

Chapter N+1 requires at least 70% on chapter N's quiz. Quiz answers can be changed before submission and are graded only on submit. There is no quiz check-answer endpoint. The default submission limit is ten new attempts per hour (`app.quiz.max-submissions-per-hour`).
