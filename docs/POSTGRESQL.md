# PostgreSQL trực tiếp trên Windows

Máy hiện có PostgreSQL 18, dịch vụ postgresql-x64-18 chạy trên localhost:5432.
Không cần Docker. H2 cũ vẫn được giữ nguyên; không tự sao chép dữ liệu H2 sang PostgreSQL.

## 1. Tạo role và database (một lần)

Dừng backend H2 cũ bằng Ctrl+C để nhường cổng API 8080.
Mở PowerShell tại thư mục backend:

```powershell
.\setup-postgres.ps1
```

- Lần hỏi đầu: mật khẩu quản trị **postgres** đã đặt khi cài PostgreSQL.
- Nếu role chưa tồn tại: đặt mật khẩu mới cho tài khoản ứng dụng **signmate** và xác nhận.
- Script tạo role signmate không có quyền superuser, database signmate do role này sở hữu.
- Role/database đã có được giữ nguyên, không reset mật khẩu, không xóa dữ liệu.
- Nếu database signmate đã có nhưng thuộc owner khác, cần người quản trị kiểm tra quyền trước khi tiếp tục.
- Nếu quên mật khẩu postgres, cần xử lý bằng tài khoản quản trị của máy; các script không đổi pg_hba.conf hoặc tắt xác thực.

## 2. Tạo bảng và nạp mock data

```powershell
.\run-postgres.ps1 -SeedMockData
```

Nhập mật khẩu **signmate**, không phải mật khẩu postgres.
Flyway tạo schema; JPA nạp đủ ít nhất 10 dòng cho từng bảng ứng dụng.
Script in số dòng rồi tự thoát, có thể chạy lại mà không nhân đôi fixture.
Bảng flyway_schema_history vẫn chỉ chứa lịch sử migration thật.
Đây là lệnh seed tường minh cho môi trường dev, không tự chạy khi mở backend bình thường.
Chi tiết: [MOCK_DATA.md](MOCK_DATA.md).
Đối với database đã có dữ liệu quan trọng, tự sao lưu bằng pgAdmin/pg_dump trước khi nạp fixture.

## 3. Chạy backend PostgreSQL

```powershell
.\run-postgres.ps1
```

Script lấy project Firebase từ .env/.env.local của frontend như trước.
Mật khẩu ứng dụng được hỏi kín trong terminal, truyền qua môi trường tiến trình con,
không lưu vào source và được khôi phục khỏi môi trường script khi kết thúc.
Nếu đã đặt DATABASE_PASSWORD trong phiên terminal, script dùng giá trị đó.
Không cần dùng lại run-local.ps1 (script đó vẫn chạy H2).

Có thể đổi host/port/user/database bằng -DatabaseHost, -DatabasePort, -DatabaseUser, -DatabaseName.
Dùng -FirebaseProjectId nếu frontend chưa có project ID.
Maven Wrapper tải dependency lần đầu; -Offline dùng cache dự án .tools/m2.

## 4. Xem dữ liệu bằng pgAdmin

Kết nối server:
- Host: localhost
- Port: 5432
- Username: signmate
- Password: mật khẩu ứng dụng vừa đặt
- Maintenance database: signmate

Đi tới Databases → signmate → Schemas → public → Tables.
Nhấp phải bảng → View/Edit Data → All Rows, hoặc dùng Query Tool:

```sql
SELECT * FROM app_users;
SELECT * FROM chapters;
SELECT * FROM lessons;
SELECT * FROM lesson_progress;
```

Có thể mở pgAdmin trong khi backend đang chạy; PostgreSQL quản lý nhiều kết nối.
Frontend vẫn dùng VITE_API_BASE_URL=http://localhost:8080.

## Cấu hình

Profile postgres dùng application-postgres.yml.
Profile prod cho triển khai vẫn dùng biến DATABASE_URL, DATABASE_USERNAME, DATABASE_PASSWORD.
Không có thay đổi tới các migration V1..V3 đã chạy trên H2.

Tài liệu chính thức: [PostgreSQL psql](https://www.postgresql.org/docs/current/app-psql.html),
[CREATE DATABASE](https://www.postgresql.org/docs/current/sql-createdatabase.html).

