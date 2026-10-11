# Complete assessment catalog (V18)

The catalog now contains 10 chapters, 30 lessons and 240 video questions.
Lesson 1 keeps its existing eight questions. V18 replaces the placeholder
questions for lessons 2–30, creates missing expanded chapters/lessons, and
publishes all catalog lessons. Each assessment has eight questions and two
correct answers in each A/B/C/D position.

`assessment-catalog.json` records the 232 new question mappings, source workbook
row, dataset label and original filename. The mapping comes from the frontend's
`src/data/theoryVocabularyMap.json`. Media is copied unchanged from the existing
local VSL dataset into the frontend's `public/videos/vsl/` directory (226 unique
additional files). These are dataset mappings, not a new expert content review.

Expanded chapters use three lessons per topic, corresponding to the existing
vocabulary levels Dễ, Trung bình and Khó. The frontend resolves `Topic · Bài N`
to that level, so assessment vocabulary is also available in the theory view.

## Deployment

For installations already on V17, deploy the accompanying frontend assets before
starting the backend with V18. All question URLs are served by the frontend at
`/videos/vsl/<filename>.mp4`; there is no runtime translation-service dependency
for assessment videos. Keep those assets in the deployed frontend build.

The migration preserves question IDs, completed progress and XP. Changed lessons
use content version 3, so unfinished older attempts must restart. Sequential
lesson and chapter-quiz gates still apply. No database reset or mock seeding is
required. For a new installation, run all Flyway migrations normally.

Migration tests verify both upgrade and fresh-install paths, all 30 published
lessons, eight questions per lesson, and balanced answer positions.
