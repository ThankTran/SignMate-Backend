# SignMate Backend

Backend Java 17, Spring Boot 3.5.16, Spring Data JPA/Hibernate và PostgreSQL.
Firebase Auth xác thực người dùng; PostgreSQL lưu dữ liệu ứng dụng.

> Clone repo chỉ lấy mã nguồn. Database, tài khoản PostgreSQL, mật khẩu và file
> `.env` trên máy tác giả không được sao chép sang máy bạn. Mỗi máy phải thiết lập
> database và mật khẩu của riêng mình.

## 1. Chuẩn bị trên máy mới (Windows / PowerShell)

- Cài **JDK 17** và cấu hình `JAVA_HOME` trỏ tới thư mục JDK (không phải thư mục `bin`).
- Cài **PostgreSQL** kèm công cụ dòng lệnh `psql`. Script mặc định tìm PostgreSQL 18;
  nếu dùng phiên bản/vị trí khác, truyền `-PostgresBin` như ví dụ bên dưới.
- Ghi nhớ mật khẩu tài khoản quản trị **postgres** đã chọn lúc cài PostgreSQL.
- Có kết nối Internet để Maven tải dependencies và backend xác minh Firebase token.
- Có Firebase Project ID giống frontend. Không cần cài Maven riêng: repo có Maven Wrapper.

Mở PowerShell tại thư mục vừa clone:

```powershell
cd .\AISC2026-SignMate_Backend
java -version
javac -version
Get-Service *postgres*
```

Dịch vụ PostgreSQL cần ở trạng thái `Running`. Nếu chưa chạy, mở `services.msc`,
chọn dịch vụ PostgreSQL đúng phiên bản và Start. Cổng database mặc định là `5432`;
cổng API backend là `8080`.

Nếu PowerShell báo không cho chạy script, có thể cho phép trong **terminal hiện tại**:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
```

Chỉ thực hiện với repo bạn tin cậy; thiết lập này hết hiệu lực khi đóng terminal.

## 2. Phân biệt hai mật khẩu PostgreSQL

| Tài khoản | Mật khẩu nào? | Dùng lúc nào? |
|---|---|---|
| `postgres` | Mật khẩu quản trị đã đặt khi cài PostgreSQL **trên máy bạn** | `setup-postgres.ps1` hỏi `Password:` |
| `signmate` | Mật khẩu ứng dụng bạn đặt khi setup tạo role mới | `run-postgres.ps1` và `run-postgres.ps1 -SeedMockData` |

Không nhập mật khẩu của chủ repo, GitHub, Firebase hoặc pgAdmin Master Password
thay cho mật khẩu PostgreSQL. Khi nhập mật khẩu trong terminal, ký tự có thể không
hiện lên; nhập xong nhấn Enter. Không gửi mật khẩu vào chat hay commit vào Git.

## 3. Tạo tài khoản và database (chạy lần đầu)

```powershell
.\setup-postgres.ps1
```

Trình tự lời nhắc:

1. `Password:` → nhập mật khẩu **postgres hiện tại trên máy bạn**.
2. Nếu chưa có role `signmate`, script hỏi mật khẩu mới cho **signmate**, rồi yêu cầu
   nhập lại để xác nhận. Hãy lưu mật khẩu này để chạy backend ở bước sau.
3. Script tạo database `signmate`, owner là `signmate`, nếu database chưa tồn tại.

Script không reset mật khẩu của role đã tồn tại và không xóa database cũ.
Nếu `signmate` đã tồn tại, dùng mật khẩu đã đặt cho role đó; không mặc định coi nó
là mật khẩu vừa nhập cho `postgres`. Nếu database cũ thuộc owner khác, cần kiểm tra
quyền bằng tài khoản quản trị trước khi chạy migration.

Nếu PostgreSQL được cài ở nơi khác, ví dụ phiên bản 17:

```powershell
.\setup-postgres.ps1 -PostgresBin "C:\Program Files\PostgreSQL\17\bin"
```

Nếu dùng cổng khác:

```powershell
.\setup-postgres.ps1 -DatabaseHost 127.0.0.1 -DatabasePort 5433
```

Nhớ dùng cùng host/port khi chạy backend.

## 4. Cấu hình Firebase

Backend và frontend phải dùng **cùng Firebase Project ID**. Nếu hai repo đặt cạnh nhau:

```text
thu-muc-lam-viec/
  AISC2026-SignMate_Backend/
  AISC2026-SignMate_Frontend/
    .env.local
```

`run-postgres.ps1` tự đọc `VITE_FIREBASE_PROJECT_ID` từ `.env` hoặc `.env.local` của
frontend. Nếu chưa clone frontend, đổi tên thư mục frontend hoặc muốn cấu hình
rõ ràng, truyền `-FirebaseProjectId` khi chạy như ở bước 6.

Project ID lấy từ Firebase Console → Project settings. Không dùng API key thay
cho Project ID. Backend không cần service-account private key để xác minh token.

**Spring Boot và các script chạy trực tiếp không tự nạp `.env` của backend.**
Chỉ tạo file `.env` không đủ để cấu hình các lệnh PowerShell; dùng tham số script
hoặc biến môi trường. Docker Compose ở phần dưới mới tự đọc `.env`.

## 5. Tạo bảng và nạp dữ liệu mẫu (development, tùy chọn)

```powershell
.\run-postgres.ps1 -SeedMockData
```

Nhập mật khẩu **signmate**. Lệnh chạy migration, nạp fixture rồi **tự thoát**;
đây không phải lệnh giữ API hoạt động. Chế độ seed không yêu cầu Firebase Project ID.

Không cần seed lại mỗi lần mở máy. Nếu bỏ qua bước này, lần chạy backend với
profile `postgres,dev` vẫn chạy migration và seed giáo trình của profile dev;
fixture người dùng mẫu chỉ được nạp khi yêu cầu rõ ràng.

Với database đã có dữ liệu quan trọng, sao lưu trước khi nạp fixture PostgreSQL;
lệnh này không tự tạo bản sao lưu PostgreSQL. Dữ liệu H2 cũ không được chuyển sang
PostgreSQL. Xem [MOCK_DATA.md](docs/MOCK_DATA.md).

## 6. Chạy backend

Nếu frontend đã cấu hình Firebase và đặt đúng thư mục bên cạnh:

```powershell
.\run-postgres.ps1
```

Hoặc truyền Project ID thật của nhóm (thay giá trị ví dụ):

```powershell
.\run-postgres.ps1 -FirebaseProjectId "your-firebase-project-id"
```

Nhập mật khẩu **signmate** và giữ terminal mở. Dừng bằng `Ctrl+C`.
Lần đầu Maven có thể cần thời gian tải dependencies; không dùng `-Offline` trên
máy mới vì cache `.tools/m2` không đi theo Git.

Nếu cần đổi kết nối:

```powershell
.\run-postgres.ps1 -FirebaseProjectId "your-firebase-project-id" -DatabaseHost 127.0.0.1 -DatabasePort 5433
```

Mật khẩu được hỏi kín và không ghi vào source. Nếu terminal đã có biến
`DATABASE_PASSWORD`, script sử dụng giá trị đó thay vì hỏi lại.

Mở **terminal thứ hai** để kiểm tra:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Kết quả cần có `status: UP`. Health thành công xác nhận API hoạt động; API nghiệp vụ
vẫn cần Firebase ID token hợp lệ, không có tài khoản đăng nhập demo hay cách bỏ qua xác thực.

## 7. Kết nối frontend và luyện tập AI

Trong `.env.local` của frontend, giữ đầy đủ cấu hình Firebase của nhóm và đặt:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
VITE_USE_MOCK=false
VITE_DEMO=false
```

Chạy tại thư mục frontend:

```powershell
npm ci
npm run dev
```

Đăng nhập bằng Firebase; tài khoản đăng nhập bằng email/mật khẩu cần xác minh email
để truy cập API ứng dụng. Dữ liệu fixture SQL không tạo tài khoản Firebase có thể
đăng nhập. Nếu frontend chạy trên origin khác cổng 5173, cấu hình
`CORS_ALLOWED_ORIGINS` ở terminal backend trước khi khởi động lại.

**HandSign là dịch vụ riêng**, không nằm trong tiến trình Spring Boot. Để chấm động
tác từ camera, clone/cài đặt repo `HandSign` theo README của repo đó, tải model bằng
`python scripts/download_model.py`, rồi chạy `run-api.ps1` ở terminal riêng.
Frontend đã tích hợp dùng HandSign tại cổng `8001`; cấu hình proxy/URL nằm trong
repo frontend. Người clone HandSign mới phải cài dependencies, không trông chờ
thư viện `.verification` hoặc model đã tải trên máy tác giả.

| Dịch vụ | Cổng local mặc định | Vai trò |
|---|---|---|
| PostgreSQL | 5432 | Database |
| Spring Boot | 8080 | Tài khoản, học tập, tiến độ, phiên luyện tập |
| Frontend Vite | 5173 | Giao diện |
| HandSign | 8001 | Nhận diện, điểm động tác, nhận xét, video mẫu |

Spring Boot lưu phiên/thời gian/XP; điểm HandSign hiện được frontend đọc riêng,
không tự lưu vào trường `accuracy` của phiên Spring Boot. Giới hạn phiên luyện tập
mặc định của backend là 5 phiên/ngày.

## 8. Những lần chạy sau và cập nhật repo

Sau khi setup thành công, mỗi lần làm việc chỉ cần PostgreSQL đang chạy và:

```powershell
.\run-postgres.ps1
```

Không cần chạy setup hoặc seed lại. Khi nhận bản cập nhật của nhóm:

```powershell
git pull
.\run-postgres.ps1
```

Dừng backend trước khi cập nhật. Flyway tự áp dụng migration mới khi khởi động;
không sửa migration đã chạy hoặc xóa database để chữa lỗi migration.
Mật khẩu PostgreSQL trên máy bạn không thay đổi theo `git pull`.

## 9. Xử lý lỗi thường gặp

### `password authentication failed for user "postgres"`

Đây là lỗi xác thực quản trị trên **máy đang chạy lệnh**, không phải lỗi clone repo.
Nhập mật khẩu đặt lúc cài PostgreSQL trên máy đó. Mật khẩu `signmate` không thay thế
được mật khẩu `postgres`. Kiểm tra trực tiếp (đổi đường dẫn nếu cần):

```powershell
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -h 127.0.0.1 -p 5432 -U postgres -d postgres -W
```

Nếu vẫn thất bại, kiểm tra đúng instance/port và dùng quy trình khôi phục mật khẩu
quản trị nếu đã quên. Cài lại repo hoặc đổi mật khẩu trên máy người khác không sửa
được lỗi này. Nếu đã đăng nhập được vào psql, đổi mật khẩu bằng `\password postgres`;
**không gõ mật khẩu trực tiếp sau dấu nhắc `postgres=#`**. Nếu dấu nhắc thành
`postgres-#`, nhấn `Ctrl+C` để hủy câu lệnh đang nhập. Thoát bằng `\q`.

Nếu từng sửa tạm `pg_hba.conf` sang `trust` để khôi phục mật khẩu, phải khôi phục
xác thực mật khẩu ngay sau đó; không để cấu hình `trust` như giải pháp chạy lâu dài.
Xem [cơ chế xác thực PostgreSQL](https://www.postgresql.org/docs/current/auth-pg-hba-conf.html).

### `password authentication failed for user "signmate"`

Nhập mật khẩu **signmate** đã chọn ở bước 3. Chạy lại setup không đổi mật khẩu của
role đã tồn tại. Nếu quên, đăng nhập psql bằng quản trị `postgres`, chạy
`\password signmate`, đặt mật khẩu mới rồi dùng mật khẩu mới khi chạy backend.
Nếu terminal đang giữ giá trị `DATABASE_PASSWORD` cũ, xóa biến của phiên terminal
để script hỏi lại:

```powershell
Remove-Item Env:DATABASE_PASSWORD -ErrorAction SilentlyContinue
```

### Không kết nối được database / `connection refused`

Kiểm tra dịch vụ PostgreSQL đang chạy, đúng host/port. Nếu máy có nhiều phiên bản,
kiểm tra dịch vụ và thư mục dữ liệu bằng:

```powershell
Get-CimInstance Win32_Service |
  Where-Object Name -Like '*postgres*' |
  Format-List Name, State, PathName
```

### Không tìm thấy `psql`, `java`, hoặc lỗi `JAVA_HOME`

Dùng `-PostgresBin` cho setup; cài JDK và đặt `JAVA_HOME` đúng thư mục JDK.
Mở terminal mới sau khi sửa PATH. Kiểm tra cả `java -version` và `javac -version`.

### `Set FIREBASE_PROJECT_ID...`, API 401 hoặc 403

Truyền `-FirebaseProjectId`, kiểm tra frontend/backend cùng Firebase project,
đăng nhập lại và xác minh email. Health endpoint không cần đăng nhập nhưng API
nghiệp vụ cần bearer token; mở URL API trực tiếp trên thanh địa chỉ không tự gửi token.

### Cổng 8080 đã được sử dụng

Kiểm tra `http://localhost:8080/actuator/health`. Nếu backend đã chạy ở terminal
khác, dùng phiên đó hoặc dừng nó bằng `Ctrl+C` trước khi chạy bản mới. Không chạy
hai bản chỉ để thử lại mật khẩu.

### Flyway, quyền schema hoặc Maven tải dependency thất bại

Đọc lỗi đầu tiên phía trên dòng `PostgreSQL run failed`. Database `signmate` mới
được tạo phải thuộc role `signmate`; database cũ cần kiểm tra owner/quyền.
Không tự xóa database hoặc chạy Flyway `repair`. Với lỗi tải Maven, kiểm tra mạng,
proxy và JDK; thử `./invoke-maven.ps1 verify` khi đã xử lý cấu hình môi trường.

## 10. Các cách chạy khác

### H2 local, không cần PostgreSQL

```powershell
.\run-local.ps1 -FirebaseProjectId "your-firebase-project-id"
```

Dùng database riêng tại `data/signmate.mv.db`, không phải PostgreSQL vừa tạo.
Không mở hai instance cùng file H2. Firebase vẫn cần được cấu hình.

### Docker Compose

Cần Docker Engine đang hoạt động. Sao chép cấu hình **nếu chưa có `.env`**:

```powershell
Copy-Item .env.example .env
```

Điền `FIREBASE_PROJECT_ID`, `DATABASE_PASSWORD` và `CORS_ALLOWED_ORIGINS` của bạn,
rồi chạy:

```powershell
docker compose up --build
```

Compose tạo PostgreSQL 17 trong container riêng và backend ở cổng 8080; không cần
chạy `setup-postgres.ps1` cho database container. Cấu hình hiện dùng profile `prod`,
chỉ chạy migration schema, **không tự nạp giáo trình/fixture dev**. Vì vậy nên dùng
quy trình Windows phía trên nếu cần bộ dữ liệu mẫu để phát triển frontend.

Database Docker nằm trong volume `signmate-db`. Đổi mật khẩu trong `.env` không
đổi mật khẩu database đã khởi tạo trong volume; cần đổi bằng PostgreSQL và cập
nhật cấu hình cho khớp. Không xóa volume để chữa lỗi đăng nhập nếu cần giữ dữ liệu.
Không commit `.env`.

## Build, kiểm thử và tài liệu

```powershell
.\invoke-maven.ps1 verify
```

Linux/macOS có thể dùng `bash mvnw verify`. Test dùng database H2 memory riêng.
Build tạo `target/signmate-backend-1.0.0.jar`; khi chạy JAR trực tiếp, phải tự truyền
profile, Firebase và thông số database qua môi trường vì không có script hỏi mật khẩu.
Profile `prod` yêu cầu `FIREBASE_PROJECT_ID`, `CORS_ALLOWED_ORIGINS`, `DATABASE_URL`,
`DATABASE_USERNAME`, `DATABASE_PASSWORD` đầy đủ.

- [API và payload](docs/API.md)
- [Ví dụ HTTP](docs/requests.http)
- [Kiến trúc](docs/ARCHITECTURE.md)
- [PostgreSQL và pgAdmin](docs/POSTGRESQL.md)
- [Dữ liệu mẫu](docs/MOCK_DATA.md)
- [Chính sách phần thưởng](REWARDS.md)

