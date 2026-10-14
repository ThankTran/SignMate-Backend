# PostgreSQL online dùng chung qua Supabase

Mỗi máy chạy frontend và backend riêng. Tất cả backend dùng cùng project Supabase,
qua Session pooler port 5432. SignMate giữ cơ chế đăng nhập bằng app_users,
không chuyển sang Supabase Auth.

## Chuẩn bị project

Tạo project tại https://supabase.com/dashboard. Lưu database password riêng.
Trong Connect chọn Session pooler, lấy Host và User (postgres.<project-ref>).
Không dùng Transaction pooler port 6543 cho Hibernate/Flyway.
Tắt Data API trước khi nhập bảng SignMate: backend dùng JDBC và không cần
công khai bảng public qua REST của Supabase.

## Chuyển dữ liệu hiện có

Database online trống không tự có tài khoản local. Dừng các backend ghi dữ liệu
nguồn trong lúc sao lưu/chuyển dữ liệu. Sao lưu schema public bằng pg_dump
--no-owner --no-acl, gồm dữ liệu tài khoản, quan hệ và flyway_schema_history.
Giữ dump ngoài Git. Kiểm tra phiên bản PostgreSQL nguồn/đích trước khi restore;
đặc biệt nguồn hiện tại là PostgreSQL 18. Restore vào project mới trước khi
khởi động backend. Không dùng --clean hay ghi đè database đang có dữ liệu.
Đối chiếu số dòng và UUID sau restore. Dữ liệu riêng ở các máy khác cần được
đối chiếu và nhập riêng, không tự gộp tài khoản trùng email.

## Backend từng máy

Thay hai giá trị dưới bằng thông tin trong Connect:

```powershell
.\run-supabase.ps1 -DatabaseHost 'aws-0-REGION.pooler.supabase.com' -DatabaseUser 'postgres.PROJECTREF'
```

Nhập mật khẩu tại prompt ẩn hoặc cấp DATABASE_PASSWORD qua môi trường.
Script không tự đọc .env, không fallback localhost, không bật dev seed.
Dùng profile prod, tối đa 3 kết nối/backend. TLS sslmode=require mã hóa kết nối;
kiểm tra danh tính server cần verify-full và CA phù hợp.
Chạy một backend đầu tiên để hoàn tất Flyway rồi mở các máy còn lại.
Chỉ người vận hành backend giữ database password; không đưa vào frontend/Git.

Frontend .env.local mỗi máy, sau đó khởi động lại Vite:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
VITE_USE_MOCK=false
VITE_VIDEO_CALL_MODE=real
VITE_DEMO=false
```

## Kiểm chứng

- Đăng nhập cùng tài khoản trên hai máy, kiểm tra ID trong Hồ sơ khớp nhau.
- Tạo tài khoản khác, tìm theo ID, gửi lời mời và lịch hẹn qua hai backend.
- Hoàn thành cuộc gọi thực, kiểm tra lịch sử và bảng xếp hạng theo bộ lọc.

Database chung không thay thế TURN cho WebRTC xuyên mạng. SSE ở từng backend;
cần kiểm chứng fallback polling khi hai người dùng kết nối khác backend.
Không cần mở cổng PostgreSQL của máy cá nhân.

Tham khảo:
https://supabase.com/docs/guides/getting-started/quickstarts/spring-boot
https://supabase.com/docs/guides/platform/migrating-to-supabase/postgres

## Script chuyển dữ liệu cho project đã cấu hình

Dừng tất cả backend ghi vào database local và chưa mở backend Supabase.
Chạy `.\migrate-to-supabase.ps1 -Apply`, nhập mật khẩu local rồi Supabase.
Script giữ backup trong data/ (Git ignore), thử restore đầy đủ rồi rollback,
kiểm tra số dòng mỗi bảng và chỉ commit lần restore chính thức khi thành công.
Không có -Apply thì chỉ chạy thử rồi rollback. Nếu public đã có bảng/view/sequence,
script từ chối ghi đè. PostgreSQL 18 -> 17 không được đảm bảo tương thích tuyệt đối;
lần thử restore kiểm chứng SQL thực tế trên đích trước khi commit.
Sau thông báo Migration committed, chạy `.\run-supabase.ps1` trên từng máy.
Không tiếp tục dùng run-postgres.ps1 nếu muốn dữ liệu mới được ghi vào Supabase.
Các file backup chứa dữ liệu nhạy cảm; giữ riêng, không chia sẻ hoặc commit.
