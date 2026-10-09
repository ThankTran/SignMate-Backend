# SignMate — bàn giao backend integrity

Phạm vi: 23 yêu cầu, giữ tên endpoint và cấu trúc ErrorBody; không sửa frontend hoặc migration V1–V14 (bao gồm V2/V10).

## Hành vi đã triển khai

| Nhóm | Thay đổi | Kiểm thử |
|---|---|---|
| 1 | Practice chỉ award khi `verified=true` phía server; giữ 5 phiên/ngày, finish idempotent. Một hàm làm tròn tỷ lệ đậu cho preview/finish. Refresh tim khi mở bài; next tính đúng các chu kỳ đã trôi qua, trả null khi đầy. | BackendHardeningTest, PolicyHardeningTest, ApiIntegrationTest |
| 2 | Presence dùng JPQL UPDATE riêng không sửa version; `lastSeenAt` excluded và AppUser DynamicUpdate tránh ghi đè presence khi sửa profile. | BackendHardeningTest, UserConcurrencyTest (hai persistence contexts, presence commit sau khi profile đã đọc) |
| 3 | Heartbeat caller/callee riêng; 60 giây kể từ accept/match để ping lần đầu. GET/signals/messages/history không khóa hoặc expire; cleanup và mutation mới expire dưới lock. Match đọc tối đa 100 ứng viên không khóa, rồi khóa user/ticket từng ứng viên bằng SKIP LOCKED; kiểm tra lại sau khóa. Chủ đề NFC/case-insensitive/gộp whitespace. Block khóa user trước call, kết thúc call và emit event, xóa ticket; unblock xóa friendship blocked, không tự khôi phục bạn bè. Reports lưu đối tượng bị báo cáo. | BackendHardeningTest, CallConcurrencyTest, PolicyHardeningTest, ApiIntegrationTest |
| 4 | Một bộ dựng publicCard áp dụng stats/profile/presence privacy; FriendDto dùng lại card. Stats bị ẩn trả null ở xp/level, không đổi tên field. Chủ sở hữu luôn thấy dữ liệu của mình. | BackendHardeningTest, ApiIntegrationTest |
| 5 | Quiz chỉ xét bài published và lấy câu hỏi published; chương không có bài published vẫn locked. V16 đưa 2 chương/6 lesson metadata và 8 câu VSL đã được chấp thuận ở bài 1 vào migration production; không ghi đè editorial rows đã tồn tại. Bỏ Firebase project khỏi required production env; đánh dấu deprecated các adapter legacy. | ProductionMigrationsTest (fresh install + upgrade V14), BackendHardeningTest |
| 6 | Native forwarded headers với trusted proxy regex, rate limit dùng remoteAddr đã xử lý. Error handlers 400/406/415/503 và log throwable/requestId; Hibernate SQL WARN. Body limit chạy sau Security/CORS. Làm sạch profile, NFC trước validation. Login BCrypt quá 72 byte trả 401. Quiz có server session/deadline; SSE tắt mặc định qua flag. | ApiProtectionTest, ApiErrorsHardeningTest, BackendHardeningTest |
| 7 | Index attempt/practice, hearts >=0 và default content_version=2. Weekly rank COUNT DB; mutual friends JOIN trên friendship thay cho quét AppUser; call history fetch participants + một batch friendship IDs. Cleanup dữ liệu cũ 30 ngày. Ghi rõ hard-delete policy với shared call history. Seeder dùng ngày hiện tại theo app.zone. | ProductionMigrationsTest, BackendHardeningTest, ApiIntegrationTest, MockDataSeederTest |

## Migration mới

- `V15__backend_integrity.sql`: practice verified, caller/callee ping + backfill, reported_user_id + backfill/FK, quiz_sessions, 3 index, constraint hearts, content_version default.
- `V16__production_curriculum.sql`: nội dung production đã được phê duyệt ở V10, chạy cả khi production chưa từng có seed V2; không replay/sửa V2 hoặc V10. Bài chưa có video xác thực không published. Các file video `/videos/vsl/D*.mp4` vẫn cần được phục vụ từ hệ thống media/frontend hiện có.
- Demo V2 và MockDataSeeder vẫn chỉ dành cho local/dev/staging/test. Không thêm `db/seed` vào prod.

## Chính sách mặc định và điểm cần chủ sản phẩm xác nhận

1. **AI practice:** không có endpoint nhận `verified` từ client. Backend hiện chưa có tích hợp AI xác thực nên các phiên thông thường nhận 0 XP. Một tích hợp AI đáng tin cậy phải ghi kết quả verified trước finish; cần chốt ngưỡng accuracy/thời lượng tối thiểu và nguồn bằng chứng. Không dùng thời gian chờ đơn thuần để chứng minh đã luyện tập thành công.
2. **Privacy:** name/avatar/id là card nhận diện cơ bản. xp/level theo statsPrivacy; curriculumLevel/userType theo profilePrivacy; presence chỉ hiện khi cả profilePrivacy và friendListPrivacy cho phép. Mutual count theo friendListPrivacy. Field bị ẩn trả null (isOnline false); cần xác nhận UX frontend chịu được null.
3. **Quiz:** `app.quiz.duration-seconds` mặc định 600. GET tạo một cửa sổ cho user/chapter, GET lại không gia hạn. Submit quá hạn ghi score=0, passed=false, XP=0; lưu review và đóng cửa sổ. Một lần GET tiếp theo sau submit bắt đầu cửa sổ mới. Retry cùng userSessionId trả kết quả cũ. Khi cửa sổ đã hết hạn, phải submit để đóng trước khi mở lượt mới. Response GET thêm durationSeconds/startedAt/deadline; chưa sửa frontend để hiển thị deadline.
4. **Call:** timeout mỗi bên 60 giây; bắt đầu tính từ accept/match. Read không tự expire, cleanup mặc định mỗi 30 giây nên GET có thể thấy trạng thái cũ trong khoảng chờ cleanup. SSE chỉ có khi `app.calls.sse-enabled=true`; mặc định false, polling giữ nguyên.
5. **Block/unblock:** unblock không khôi phục quan hệ bạn bè cũ; cần gửi lời mời mới. Block xóa ticket của cả hai người để tránh ghép tiếp trong transaction đó.
6. **Retention/account deletion:** cleanup giữ nội dung call đã kết thúc và notification đã đọc trong 30 ngày. AccountDeletionService giữ lựa chọn hard delete lịch sử call và nội dung của cả hai phía, được ghi rõ trong code theo phương án được phép trong yêu cầu; cần xác nhận nếu muốn chuyển sang ẩn danh và bảo toàn lịch sử phía đối phương.
7. **Proxy:** `server.forward-headers-strategy=native`, Tomcat `TRUSTED_PROXY_REGEX` mặc định chỉ loopback. Triển khai phải đặt regex đúng IP proxy thật và proxy phải thay header forwarded từ client. Không đặt regex tin mọi IP.

## Kiểm chứng

Suite PostgreSQL: 61 test pass, 0 failure/error (52 integration/concurrency trên PostgreSQL 18.4, 2 migration test H2 và 7 unit test). Toàn bộ 72 test H2 pass, 0 failure/error. Sau chỉnh sửa cuối ở validation login, chạy lại BackendHardeningTest và LocalAuthTest: 15 test pass, gồm mật khẩu ASCII 73 ký tự và mật khẩu UTF-8 vượt 72 byte. Các log được lưu trong target, không commit. PostgreSQL thử nghiệm nằm trong target, port 55449, chỉ bind loopback; không dùng database ứng dụng. Khi bàn giao đã xác nhận PostgreSQL thử nghiệm không còn chạy.

## Danh sách file sửa/thêm

- `docs/BACKEND_INTEGRITY.md`
- `src/main/java/com/signmate/api/ApiErrors.java`
- `src/main/java/com/signmate/api/CallController.java`
- `src/main/java/com/signmate/api/FriendDto.java`
- `src/main/java/com/signmate/api/LocalAuthController.java`
- `src/main/java/com/signmate/api/Requests.java`
- `src/main/java/com/signmate/config/ProductionEnvironment.java`
- `src/main/java/com/signmate/config/RequestBodyLimitFilter.java`
- `src/main/java/com/signmate/domain/AppUser.java`
- `src/main/java/com/signmate/domain/CallReport.java`
- `src/main/java/com/signmate/domain/CallSession.java`
- `src/main/java/com/signmate/domain/PracticeSession.java`
- `src/main/java/com/signmate/domain/QuizSession.java`
- `src/main/java/com/signmate/seed/MockDataSeeder.java`
- `src/main/java/com/signmate/service/AccountDeletionService.java`
- `src/main/java/com/signmate/service/CallService.java`
- `src/main/java/com/signmate/service/HeartsPolicy.java`
- `src/main/java/com/signmate/service/LearningService.java`
- `src/main/java/com/signmate/service/LocalAuthService.java`
- `src/main/java/com/signmate/service/OrmStore.java`
- `src/main/java/com/signmate/service/PracticeService.java`
- `src/main/java/com/signmate/service/SocialService.java`
- `src/main/java/com/signmate/service/StatsService.java`
- `src/main/java/com/signmate/service/UserCreationService.java`
- `src/main/java/com/signmate/service/UserService.java`
- `src/main/resources/application.yml`
- `src/main/resources/db/migration/V15__backend_integrity.sql`
- `src/main/resources/db/migration/V16__production_curriculum.sql`
- `src/test/java/com/signmate/ApiIntegrationTest.java`
- `src/test/java/com/signmate/ApiProtectionTest.java`
- `src/test/java/com/signmate/BackendHardeningTest.java`
- `src/test/java/com/signmate/CallConcurrencyTest.java`
- `src/test/java/com/signmate/ProductionMigrationsTest.java`
- `src/test/java/com/signmate/UserConcurrencyTest.java`
- `src/test/java/com/signmate/api/ApiErrorsHardeningTest.java`
- `src/test/java/com/signmate/service/PolicyHardeningTest.java`
