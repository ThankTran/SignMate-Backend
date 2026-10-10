# Theory, assessments and daily quests

Deploy this backend (Flyway V17) before the corresponding frontend update.

- `GET /api/lessons/{id}/theory` exposes unlocked theory metadata independently
  of assessment publication. Existing lesson/answer endpoints continue to deny
  access to unpublished assessments.
- `POST /api/lessons/{id}/theory/complete` records self-reported theory completion
  on `lesson_progress.theory_completed_at`. It grants no XP and cannot pass an
  assessment or unlock prerequisites by itself. Calls require the current user
  and the same sequence/chapter access checks as the learning path.
- Lesson cards add `theoryUnlocked` and `theoryCompleted`. Passing a published
  lesson assessment opens subsequent eligible theory even when the next
  assessment lacks approved media. Every preceding lesson assessment must be completed, including unpublished
  assessments. An unavailable assessment blocks subsequent lessons and the chapter quiz.
- Daily `lesson` quest tracks theory completed today in `app.zone`. Daily `quiz`
  quest tracks either a lesson assessment or chapter quiz passed with at least
  70%. Assessment XP is displayed on the quiz quest, not on the theory quest.
- Old browser-only theory flags are not imported as verified server completion;
  learners can finish/revisit theory to save it. Existing assessment results
  and XP are preserved.

Regression coverage in `ApiIntegrationTest` verifies independent quests, locked
theory rejection, next-theory access with an unpublished assessment, and the
existing maximum of five queries for the learning path.
