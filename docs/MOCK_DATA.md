# Mock data local

## Dữ liệu bạn bè và cuộc gọi cho tài khoản đang đăng nhập (PostgreSQL)

Chạy `./seed-social-demo.ps1 -Email 'hongthanh3aqn@gmail.com'` và nhập mật khẩu role
`signmate` tại lời nhắc kín của PowerShell, giống `run-postgres.ps1`. Nếu phiên terminal
đã có `DATABASE_PASSWORD`, script dùng giá trị đó và không hỏi lại. Script chỉ thêm dữ liệu vào tài khoản đã
tồn tại: 4 bạn bè, 3 lời mời nhận, 2 lời mời gửi và 6 cuộc gọi đã kết thúc trong
30 giờ gần nhất. Sau đó tải lại trang frontend.

Script tạo 9 hồ sơ `[MOCK]` không có thông tin đăng nhập, không đặt trạng thái online,
không thêm hàng đợi ghép cặp, không thay đổi tiến độ/XP hay quan hệ hiện có.
Toàn bộ thao tác chạy trong một transaction; email không có hoặc trùng nhiều tài khoản
sẽ khiến thao tác thất bại. Script ưu tiên `login_email` giống luồng đăng nhập local;
chỉ tìm theo email hồ sơ khi không có tài khoản đăng nhập tương ứng. Có thể chỉ định
`-UserId '<UUID>'` để chọn chính xác tài khoản có email đó. Có thể chạy lại mà không nhân đôi dữ liệu hoặc đặt lại
trạng thái lời mời đã xử lý. Chỉ dùng trên database local/demo.

## Bộ dữ liệu mẫu tổng quát

Với PostgreSQL đã chọn, dùng `.\run-postgres.ps1 -SeedMockData`.
Hướng dẫn tạo database và role: [POSTGRESQL.md](POSTGRESQL.md).
Các bước bên dưới dành riêng cho H2.

Chạy từ thư mục backend sau khi dừng backend và **Disconnect H2 Console**:

```powershell
.\seed-mock-data.ps1
```

Script sao lưu database hiện tại vào `.tools/backups/`, nạp qua **JPA/Hibernate trong một transaction**,
in số dòng từng bảng, rồi tự tắt ứng dụng seed. Không cần Docker, không thêm migration giả.
Nếu có sẵn cache Maven dự án, dùng `.\seed-mock-data.ps1 -Offline`.

Dữ liệu chỉ được tạo khi gọi seed rõ ràng; chạy backend bình thường không thêm dữ liệu.
Seeder không bật trong profile prod. Script cố định đích là H2 local `data/signmate.mv.db`.
Có thể chạy lại: các khóa dữ liệu mẫu cố định giúp tránh nhân đôi. Không xóa hoặc thay thế dữ liệu đang có.
Không chạy seed đồng thời với ứng dụng/H2 Console.

| Bảng | Tổng dòng trên database ban đầu |
|---|---:|
| app_users | 10 |
| chapters | 10 |
| lessons | 30 |
| questions | 240 |
| lesson_attempts | 30 |
| answers | 240 |
| lesson_progress | 30 |
| quiz_attempts | 10 |
| xp_events | 40 |
| friendships | 10 |
| notifications | 10 |
| call_sessions | 10 |
| call_reviews | 20 |
| call_reports | 10 |
| call_signals | 20 |
| chat_messages | 20 |
| match_tickets | 10 |
| match_lock | 10 |
| practice_sessions | 10 |

Các tài khoản mẫu có Firebase UID `mock-signmate-1` … `mock-signmate-10`,
email miền `example.invalid`. Đây là dữ liệu SQL, **không phải tài khoản Firebase có thể đăng nhập**.
Mỗi tài khoản có 3 bài hoàn thành + 1 quiz, tổng 490 XP có sự kiện XP tương ứng.
Lịch sử mẫu ngày 24/09/2026. Không tự gán tiến độ này cho tài khoản thật của bạn.

Cuộc gọi mẫu đã kết thúc; hàng đợi hết hạn để không ghép người thật với tài khoản mock.
Signals chứa payload minh họa, không phải SDP/ICE dùng để kết nối.
Reports gắn nhãn MOCK, không phải tố cáo thật. Nội dung khóa học bổ sung cũng là mẫu, chưa có video thật.

Ứng dụng chỉ khóa hàng `match_lock.id=1`; các hàng 2..10 là dữ liệu dự phòng không tham gia thuật toán.
`flyway_schema_history` là bảng hệ thống: giữ nguyên lịch sử migration, không chèn dòng giả để đủ 10.

Lộ trình frontend hiện có bản vẽ tọa độ dành cho 2 chương. 8 chương bổ sung dùng để kiểm thử database/API;
muốn hiển thị cả 10 chương đẹp trên giao diện cần mở rộng layout SVG/phân trang, không phải đổi dữ liệu thật.
