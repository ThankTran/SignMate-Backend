# SignMate Backend

Backend Java 17 + Spring Boot 3.5.16, dùng **Spring Data JPA / Hibernate ORM**.
Tương thích React/Vite frontend ở thư mục bên cạnh; giữ Firebase Auth hiện có và lưu dữ liệu nghiệp vụ trong SQL.

## Chạy nhanh trên Windows

**Đã chọn PostgreSQL làm database mặc định (không cần Docker).**
Chạy lần lượt trong thư mục backend:

```powershell
.\setup-postgres.ps1
.\run-postgres.ps1 -SeedMockData
.\run-postgres.ps1
```

Lệnh đầu hỏi mật khẩu quản trị PostgreSQL và đặt mật khẩu ứng dụng signmate nếu chưa có.
Hai lệnh sau dùng mật khẩu signmate. Hướng dẫn pgAdmin và cấu hình:
[POSTGRESQL.md](docs/POSTGRESQL.md).

### Phương án H2 cũ

Cần JDK 17+ và kết nối Internet ở lần đầu để Maven Wrapper tải dependencies.
Không cần cài Maven riêng.

```powershell
cd D:\AISC2026\DEMO\AISC2026-SignMate_Backend
.\run-local.ps1
```

Script lấy đúng `VITE_FIREBASE_PROJECT_ID` từ `.env` hoặc `.env.local` của frontend.
Nếu frontend chưa cấu hình, truyền project ID:

```powershell
.\run-local.ps1 -FirebaseProjectId "your-firebase-project-id"
```

Hoặc chạy trực tiếp:

```powershell
$env:FIREBASE_PROJECT_ID = "your-firebase-project-id"
.\mvnw.cmd spring-boot:run
```

API chạy ở `http://localhost:8080`; kiểm tra bằng `GET /actuator/health`.
Profile local dùng H2 **lưu bền vững** tại `data/signmate.mv.db`.
Không có tài khoản demo hay đường tắt bỏ qua xác thực. Firebase ID token hợp lệ là bắt buộc với mọi API nghiệp vụ.
Biến project ID ở backend phải giống `VITE_FIREBASE_PROJECT_ID` của frontend.
Không cần Firebase service-account private key để xác minh token.
Không chạy hai instance cùng mở một file H2; nhiều instance nên dùng PostgreSQL.

## Frontend

Thêm vào file môi trường frontend, giữ các biến Firebase đã có:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
```

Chạy frontend bằng `npm run dev` trong thư mục frontend rồi đăng nhập Firebase như trước.
Client mới tự thêm bearer token, refresh token một lần khi 401 và báo lỗi khi backend không phản hồi.

Đã nối API thật cho:
- Hồ sơ: tải/lưu tên, giới thiệu, loại người dùng và quyền riêng tư.
- Thống kê, tiến độ và mở khóa lộ trình.
- Bài học: lấy nội dung theo route lessonId, chấm đáp án, tim, hoàn thành và học lại.
- Quiz: mở khóa từ backend, bộ câu hỏi động, chấm/nộp bài và xem lại kết quả đã lưu.
- Đăng ký vẫn dùng Firebase Auth; dữ liệu hồ sơ chuyển sang ORM, không còn ghi Firestore.

`src/services/api.js` của frontend có adapter cho toàn bộ API.
**Dashboard, trang xếp hạng, bạn bè, header thông báo, video call và AI practice vẫn còn UI/demo data cũ**;
backend và client adapter cho các phần này đã có nhưng chưa thay toàn bộ state/hook demo trên các màn hình đó.
Chi tiết trường dữ liệu và trình tự tích hợp nằm trong [API.md](docs/API.md).

## Các phân hệ backend

| Phân hệ | Đã triển khai |
|---|---|
| Xác thực | Xác minh Firebase JWT, cấp hồ sơ SQL từ token, CORS giới hạn |
| Tài khoản | Hồ sơ, thiết lập riêng tư, tìm người dùng công khai |
| Học tập | Chương/bài/câu hỏi, chấm điểm phía server, tim, tiến độ, quiz |
| XP/thống kê | Chống cộng XP lặp, streak, XP tuần/ngày, bảng xếp hạng |
| Bạn bè | Gửi/nhận/chấp nhận/từ chối/xóa quan hệ, thông báo |
| Gọi luyện tập | Hàng đợi ghép theo chủ đề, mời bạn, nhận/từ chối/kết thúc, lịch sử |
| Chat/signaling | Tin nhắn, trao đổi SDP/ICE qua REST, kiểm tra thành viên |
| Đánh giá/báo cáo | Lưu review và report theo phiên gọi |
| AI practice | Lưu phiên/thời gian; nhận diện AI trả 503 khi chưa có provider |

## PostgreSQL và Docker

Sao chép `.env.example` thành `.env`, điền project ID và mật khẩu database.
Không commit `.env`.

```powershell
Copy-Item .env.example .env
# Điền giá trị trong .env trước khi chạy
docker compose up --build
```

Compose chạy backend với profile prod và PostgreSQL 17. Database dùng volume `signmate-db`.
Spring không tự đọc file `.env`; Docker Compose nạp file này.
Nếu chạy JAR không qua Docker, truyền các biến môi trường:

| Biến | Ví dụ |
|---|---|
| SPRING_PROFILES_ACTIVE | prod |
| DATABASE_URL | jdbc:postgresql://localhost:5432/signmate |
| DATABASE_USERNAME | signmate |
| DATABASE_PASSWORD | mật khẩu của bạn |
| FIREBASE_PROJECT_ID | cùng project với frontend |
| CORS_ALLOWED_ORIGINS | https://your-frontend.example |
| PORT | 8080 |

Flyway quản lý migration, Hibernate chỉ validate schema. Không sửa migration đã chạy;
thêm migration mới khi thay đổi schema/nội dung.
Cấu hình PostgreSQL/Docker đã có; chưa kiểm thử chạy container trong máy này vì Docker daemon không hoạt động.

## Nạp mock data cho tất cả bảng

Dừng backend và Disconnect H2 Console, sau đó chạy:

```powershell
.\seed-mock-data.ps1
```

Script sao lưu database trước khi nạp. Có ít nhất 10 dòng cho mỗi bảng ứng dụng,
không thay đổi lịch sử Flyway. Chạy lại không nhân đôi bộ dữ liệu mẫu.
Xem số dòng, tài khoản và giới hạn tại [MOCK_DATA.md](docs/MOCK_DATA.md).

## Build và kiểm thử

```powershell
.\mvnw.cmd verify
java -jar target/signmate-backend-1.0.0.jar
```

Linux/macOS: `bash mvnw verify`.
Test dùng H2 memory riêng, không ghi dữ liệu local/prod và không gọi tài khoản Firebase thật.
Bao phủ xác thực/CORS/claims, validation, quyền sở hữu, chấm bài phía server,
XP idempotency, yêu cầu đồng thời, mở khóa quiz, kết bạn, signaling, chat, review,
matching và lưu dữ liệu qua nhiều transaction độc lập.

API examples: [requests.http](docs/requests.http).
Danh sách route/payload/quy tắc nghiệp vụ: [API.md](docs/API.md).
Entity và kiến trúc: [ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Dữ liệu và giới hạn tích hợp

Seed gồm 2 chương, 6 bài, 48 câu hỏi. Bài 1 dùng video VSL A–D và 0–3 từ dataset đã chọn,
được phục vụ bởi frontend tại `/videos/vsl/`. Các bài chưa có video bị khóa và chưa xuất bản.
Vị trí đáp án đúng được phân bố A–D; nội dung vẫn cần nhóm biên soạn thẩm định.
Backend không giả lập điểm AI và không có mô hình nhận diện ký hiệu.
Signaling đã có nhưng client còn cần RTCPeerConnection và STUN/TURN để truyền âm thanh/video;
không có media server trong Spring Boot. UI gọi video hiện vẫn ở chế độ demo.
Các hệ thống moderation, admin CMS và thu hồi token Firebase tức thời
chưa được tích hợp; JWT được xác minh theo chữ ký và thời hạn.

## Profile local, seed và bảo vệ production

Tham khảo `.env.example` và `src/main/resources/application-example.yml`. Spring Boot không tự đọc
file `.env`: đặt các biến trong môi trường của tiến trình hoặc cấu hình IDE (không commit giá trị thật).

```powershell
# H2 file, có giáo trình mẫu
java -jar target/signmate-backend-1.0.0.jar --spring.profiles.active=local
# PostgreSQL, có giáo trình mẫu cho development
java -jar target/signmate-backend-1.0.0.jar --spring.profiles.active=postgres,dev
# Nạp dữ liệu người dùng mẫu rồi thoát; chỉ local/dev/staging
java -jar target/signmate-backend-1.0.0.jar --spring.profiles.active=local --app.seed-mock-data=true
```

`db/seed/V2` chỉ được tải bởi local/dev/staging (và test). Production chỉ tải `db/migration`,
không tự tạo giáo trình hay người dùng mẫu. Nếu database cũ đã áp dụng V2, sao lưu và kiểm tra
Flyway history trước khi chuyển profile; Flyway có thể báo migration đã áp dụng nhưng không tìm thấy.
Không tự chạy `repair` trên production; người quản trị phải quyết định cách giữ lịch sử seed cũ.

Profile `prod` từ chối khởi động nếu thiếu hoặc để trống `FIREBASE_PROJECT_ID`,
`CORS_ALLOWED_ORIGINS`, `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`.
Token đăng nhập bằng mật khẩu phải có email đã xác minh. `/api/auth/sync` là ngoại lệ để tạo
hồ sơ ngay sau đăng ký; các API ứng dụng khác vẫn bị chặn cho đến khi xác minh.

Readiness/liveness: `/actuator/health/readiness`, `/actuator/health/liveness`.
Body tối đa 1 MiB (`app.max-request-bytes`), kể cả khi không có Content-Length.
Lỗi trả `{status, code, message, requestId}` cùng `X-Request-Id`; giới hạn tần suất trả `Retry-After`.
Bucket4j giới hạn theo UID: chat 20/phút, report 5/giờ, lời mời 30/ngày,
matching 30/phút, check-answer 60/phút. Bucket nằm trong bộ nhớ từng instance;
triển khai nhiều instance cần kho bucket chung. Giới hạn lời mời 30/ngày trong database vẫn áp dụng.

Tham khảo nền tảng: [Spring Boot requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html),
[Spring Security JWT resource server](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).
