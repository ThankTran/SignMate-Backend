# Kiến trúc

Java 17 · Spring Boot 3.5.16 · Spring MVC · Spring Security OAuth2 Resource Server
· Spring Data JPA / Hibernate · Bean Validation · Flyway · PostgreSQL / H2.

```mermaid
flowchart LR
  React -->|Firebase ID token| Security[Spring Security]
  Firebase[Firebase Auth] -->|JWT| React
  Security --> Controllers[REST Controllers + DTO validation]
  Controllers --> Services[Transactional services]
  Services --> Repositories[Spring Data repositories + JPA EntityManager]
  Repositories --> Database[(PostgreSQL / H2)]
  Flyway --> Database
```

- `api/`: request records, controllers, lỗi JSON nhất quán.
- `config/`: xác minh Firebase JWT và CORS.
- `domain/`: entity JPA, quan hệ ManyToOne và ràng buộc khóa ngoại.
- `repository/`: Spring Data cho user/lesson, khóa user pessimistic.
- `service/OrmStore`: truy vấn JPQL tham số hóa và persist/lock qua EntityManager;
  không dùng JDBC hoặc nối chuỗi dữ liệu người dùng thành SQL.
- `service/`: logic quyền sở hữu, chấm điểm, mở khóa, XP, social và phiên gọi.
- `db/migration/`: schema, curriculum mẫu và ràng buộc DB. `ddl-auto=validate`;
  không dùng Hibernate tự thay schema production.
- Entity không được serialize ra API. Các response là DTO map có chủ đích,
  tránh vòng lặp quan hệ và lộ đáp án/email. Các getter quan hệ resolve Hibernate proxy trong transaction;
  Open Session in View đã tắt.

## Quan hệ

```mermaid
erDiagram
  APP_USERS ||--o{ LESSON_ATTEMPTS : owns
  CHAPTERS ||--o{ LESSONS : contains
  LESSONS ||--o{ QUESTIONS : contains
  LESSON_ATTEMPTS ||--o{ ANSWERS : records
  QUESTIONS ||--o{ ANSWERS : receives
  APP_USERS ||--o{ LESSON_PROGRESS : learns
  LESSONS ||--o{ LESSON_PROGRESS : tracks
  APP_USERS ||--o{ QUIZ_ATTEMPTS : submits
  CHAPTERS ||--o{ QUIZ_ATTEMPTS : examines
  APP_USERS ||--o{ XP_EVENTS : earns
  APP_USERS ||--o{ FRIENDSHIPS : participates
  APP_USERS ||--o{ NOTIFICATIONS : receives
  APP_USERS ||--o{ CALL_SESSIONS : participates
  CALL_SESSIONS ||--o{ CALL_SIGNALS : negotiates
  CALL_SESSIONS ||--o{ CHAT_MESSAGES : contains
  CALL_SESSIONS ||--o{ CALL_REVIEWS : reviewed
  CALL_SESSIONS ||--o{ CALL_REPORTS : reported
  APP_USERS ||--o{ PRACTICE_SESSIONS : practices
  APP_USERS ||--o| MATCH_TICKETS : queues
```

Unique constraints bảo vệ UID Firebase, một đáp án/câu/lần làm, một tiến độ/bài/user,
một cặp bạn, một review/người/cuộc gọi, idempotency keys và thứ tự câu/bài.
Transactions khóa user khi cập nhật XP; match_lock khóa ghép cặp dùng chung DB.
Trường version của user hỗ trợ optimistic versioning ngoài pessimistic lock.
Danh sách social/calls/history giới hạn 100; chat/signals có cursor. Đây là MVP,
chưa có admin CMS, phân trang toàn bộ lịch sử, scheduler dọn dữ liệu hoặc hạ tầng realtime media.

