# SignMate Backend

Backend Java 17, Spring Boot 3.5.16, Spring Data JPA/Hibernate và PostgreSQL.
PostgreSQL lưu tài khoản, mật khẩu băm, phiên đăng nhập và dữ liệu ứng dụng.

## Chạy toàn bộ bản DEMO bằng Docker

Trên máy chủ đã nhập dữ liệu, mở Docker Desktop rồi chạy trong thư mục backend.
Giữ các thư mục frontend, HandSign và API dịch VSL cạnh thư mục backend.

```powershell
docker compose -p signmate up -d --build
```

Mở `http://localhost:3080` trên máy chủ hoặc `http://<IP-máy-chủ>:3080`
trên máy cùng mạng. Nginx phục vụ frontend và chuyển tiếp các yêu cầu tới backend,
HandSign và API dịch VSL. Trình duyệt trên máy khác cần địa chỉ HTTPS đáng tin
cậy để cấp quyền camera và micro.

Hai API AI dùng chung bộ model tại `../HandSign/artifacts/recognition_model`.
Nếu thiếu, chạy script `scripts/download_model.py` trong HandSign trước.
API dịch mount dữ liệu Kaggle trong `../fast-api-trans-vsl/data`, đọc cấu hình
Ollama từ `../fast-api-trans-vsl/.env` và lưu cache model nhận dạng giọng nói
trong volume Docker. Lần build đầu và lần đầu tải model giọng nói cần Internet.
Sau khi có image, dùng `docker compose -p signmate up -d` để chạy lại toàn bộ.

Giữ tên project `signmate` trong các lệnh vận hành. File `docker-compose.override.yml` trên máy chủ gắn lại volume đã nhập dữ liệu `signmate-shared_signmate-db`.
File `.env` của máy chủ giữ mật khẩu PostgreSQL và cấu hình
`SIGNMATE_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed` để Flyway
xác thực migration V2 đã có trong bản sao Supabase. Khi mã backend thay đổi,
dùng `docker compose -p signmate up -d --build`.
Dùng `docker compose -p signmate stop` để dừng dịch vụ và giữ volume.

> Clone repo chỉ lấy mã nguồn. Database, tài khoản PostgreSQL, mật khẩu và file
> `.env` trên máy tác giả không được sao chép sang máy bạn. Mỗi máy phải thiết lập
> database và mật khẩu của riêng mình.

## 1. Chuẩn bị trên máy mới (Windows / PowerShell)

- Cài **JDK 17** và cấu hình `JAVA_HOME` trỏ tới thư mục JDK (không phải thư mục `bin`).
- Cài **PostgreSQL** kèm công cụ dòng lệnh `psql`. Script mặc định tìm PostgreSQL 18;
  nếu dùng phiên bản/vị trí khác, truyền `-PostgresBin` như ví dụ bên dưới.
- Ghi nhớ mật khẩu tài khoản quản trị **postgres** đã chọn lúc cài PostgreSQL.
- Có kết nối Internet để Maven tải dependencies.
- Không cần cài Maven riêng: repo có Maven Wrapper.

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

## 4. Tài khoản lưu trong database

Không cần Firebase. Đăng ký bằng email/mật khẩu tại frontend; backend lưu mật khẩu băm BCrypt và phiên đăng nhập trong PostgreSQL. Xem [LOCAL_AUTH.md](LOCAL_AUTH.md) về API và chuyển đổi dữ liệu cũ.

**Spring Boot và các script chạy trực tiếp không tự nạp `.env` của backend.**
Chỉ tạo file `.env` không đủ để cấu hình các lệnh PowerShell; dùng tham số script
hoặc biến môi trường. Docker Compose ở phần dưới mới tự đọc `.env`.

## 5. Tạo bảng và nạp dữ liệu mẫu (development, tùy chọn)

```powershell
.\run-postgres.ps1 -SeedMockData
```

Nhập mật khẩu **signmate**. Lệnh chạy migration, nạp fixture rồi **tự thoát**;
đây không phải lệnh giữ API hoạt động. Chế độ seed không tạo mật khẩu đăng nhập.

Không cần seed lại mỗi lần mở máy. Nếu bỏ qua bước này, lần chạy backend với
profile `postgres,dev` vẫn chạy migration và seed giáo trình của profile dev;
fixture người dùng mẫu chỉ được nạp khi yêu cầu rõ ràng.

Với database đã có dữ liệu quan trọng, sao lưu trước khi nạp fixture PostgreSQL;
lệnh này không tự tạo bản sao lưu PostgreSQL. Dữ liệu H2 cũ không được chuyển sang
PostgreSQL. Xem [MOCK_DATA.md](docs/MOCK_DATA.md).

## 6. Chạy backend

Chạy backend với PostgreSQL:

```powershell
.\run-postgres.ps1
```

Hoặc truyền Project ID thật của nhóm (thay giá trị ví dụ):

```powershell
.\run-postgres.ps1
```

Nhập mật khẩu **signmate** và giữ terminal mở. Dừng bằng `Ctrl+C`.
Lần đầu Maven có thể cần thời gian tải dependencies; không dùng `-Offline` trên
máy mới vì cache `.tools/m2` không đi theo Git.

Nếu cần đổi kết nối:

```powershell
.\run-postgres.ps1 -DatabaseHost 127.0.0.1 -DatabasePort 5433
```

Mật khẩu được hỏi kín và không ghi vào source. Nếu terminal đã có biến
`DATABASE_PASSWORD`, script sử dụng giá trị đó thay vì hỏi lại.

Mở **terminal thứ hai** để kiểm tra:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Kết quả cần có `status: UP`. Health thành công xác nhận API hoạt động; API nghiệp vụ
vẫn cần session token hợp lệ, không có tài khoản đăng nhập demo hay cách bỏ qua xác thực.

## 7. Kết nối frontend và luyện tập AI

Trong `.env.local` của frontend, đặt:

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

Đăng ký tài khoản mới bằng email/mật khẩu. Dữ liệu fixture SQL không tạo tài khoản có thể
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

### API 401 hoặc 403

Đăng nhập lại để nhận session token mới. API nghiệp vụ cần header `Authorization: Bearer <token>`.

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
.\run-local.ps1
```

Dùng database riêng tại `data/signmate.mv.db`, không phải PostgreSQL vừa tạo.
Không mở hai instance cùng file H2. Tài khoản cũng được lưu trong H2 khi dùng profile này.

### Chạy riêng backend và PostgreSQL bằng Docker Compose

Docker sẽ build Java backend và chạy PostgreSQL trong container. Bạn chỉ cần
Docker Desktop hoạt động và kết nối Internet ở lần đầu. Không cần mật khẩu
`postgres` của Windows, không chạy `setup-postgres.ps1` hoặc `run-postgres.ps1`
cho phương án này. Database Docker tách biệt với PostgreSQL/H2 trên máy.

#### Bước 1 — Chuẩn bị Docker

Cài và mở Docker Desktop, dùng Linux containers. Nếu trình cài yêu cầu WSL 2 hoặc
khởi động lại Windows, hoàn thành các bước đó trước. Kiểm tra trong PowerShell:

```powershell
docker version
docker compose version
```

`docker version` phải kết nối được tới phần Server. Nếu báo không kết nối được
Docker daemon, mở Docker Desktop và đợi Engine sẵn sàng.

#### Bước 2 — Tạo cấu hình trong thư mục backend

```powershell
cd .\AISC2026-SignMate_Backend
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
```

Sửa các giá trị sau rồi lưu file:

```dotenv
DATABASE_PASSWORD='replace-with-your-own-strong-password'
CORS_ALLOWED_ORIGINS=http://localhost:5173,http://127.0.0.1:5173
```

- Thay mật khẩu mẫu bằng mật khẩu ứng dụng **do bạn tự chọn**. Dấu nháy đơn giúp
  giữ nguyên ký tự như `$` trong mật khẩu; không dùng chính giá trị mẫu.
- Compose dùng user/database `signmate`. Khi volume còn mới, mật khẩu này được dùng
  để khởi tạo user trong container; không hỏi mật khẩu PostgreSQL trên Windows.
- `.env.example` còn có `DATABASE_URL` và `DATABASE_USERNAME`; Compose hiện ghi đè
  hai giá trị đó bằng `jdbc:postgresql://db:5432/signmate` và `signmate` trong
  `docker-compose.yml`. Không đổi hostname nội bộ `db` thành `localhost`.
- Không commit `.env` hoặc chia sẻ mật khẩu. Không ghi đè `.env` cũ khi cập nhật repo.

#### Bước 3 — Build và chạy

Dừng backend đang chạy trực tiếp nếu nó đang chiếm cổng 8080, rồi chạy:

```powershell
docker compose up --build -d backend
docker compose ps
docker compose logs -f backend
```

Lần đầu cần tải image, dependencies, build và chạy test nên có thể mất vài phút.
`-d` chạy nền; đóng terminal không tắt container. Nhấn `Ctrl+C` khi đang xem logs
chỉ thoát chế độ theo dõi log, không dừng backend.

#### Bước 4 — Kiểm tra và nối frontend

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Kết quả cần có `status: UP`. Trong cấu hình môi trường frontend:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
VITE_USE_MOCK=false
VITE_DEMO=false
```

Cấu hình `VITE_API_BASE_URL`, chạy frontend riêng bằng `npm ci` và
`npm run dev`, rồi đăng nhập. File Compose này chỉ chạy backend và database,
**không chạy frontend hoặc HandSign**. Muốn chấm động tác AI, chạy HandSign riêng
như phần 7. Nếu frontend dùng origin khác, sửa `CORS_ALLOWED_ORIGINS` rồi chạy lại
`docker compose up -d` để áp dụng cấu hình.

**Dữ liệu ban đầu:** Compose hiện dùng profile `prod`, chỉ chạy migration schema,
không tự nạp giáo trình hoặc fixture development. API khỏe không đồng nghĩa đã có
bài học mẫu. Quy trình Windows `postgres,dev` phía trên có sẵn seed cho phát triển;
không chạy seed production hoặc trỏ script seed local vào database quan trọng.

#### Bước 5 — Dừng, chạy lại và cập nhật

```powershell
# Dừng và gỡ container; giữ dữ liệu trong named volume
docker compose down

# Chạy lại với cấu hình hiện tại
docker compose up -d backend

# Sau khi nhận mã nguồn mới, build lại image backend
git pull
docker compose up --build -d backend
```

Database nằm trong named volume `signmate-db` (tên thực tế có tiền tố project).
**Không chạy `docker compose down -v` nếu muốn giữ dữ liệu**; tùy chọn `-v` xóa volume.
Sao lưu database trước các cập nhật quan trọng.

#### Lỗi Docker thường gặp

| Hiện tượng | Cách xử lý |
|---|---|
| Không tìm thấy lệnh `docker` | Cài Docker Desktop rồi mở terminal mới. |
| Không kết nối được daemon | Mở Docker Desktop, đợi Engine chạy và kiểm tra Linux containers. |
| `Set DATABASE_PASSWORD` | Kiểm tra `.env` nằm cạnh `docker-compose.yml`, đúng tên biến và không để trống. |
| Cổng 8080 bị chiếm | Dừng bản backend/container khác đang dùng cổng này trước khi chạy lại. |
| Backend chưa khỏe hoặc thoát | Xem `docker compose logs --tail 100 backend` và `docker compose logs --tail 100 db`. |
| Sai mật khẩu sau khi sửa `.env` | Volume cũ giữ mật khẩu cũ; thay `.env` không tự đổi mật khẩu trong PostgreSQL. |
| Frontend không có bài học | Profile `prod` không tự nạp seed giáo trình/fixture dev. |

Nếu volume đã được khởi tạo, giữ mật khẩu đang dùng hoặc đổi mật khẩu trong
PostgreSQL bằng tài khoản quản trị phù hợp rồi cập nhật `.env` cho khớp. Sau khi
đổi cấu hình, chạy `docker compose up -d`; chỉ `docker compose restart` không cập
nhật biến môi trường của container. Không xóa volume để chữa lỗi đăng nhập khi
cần giữ dữ liệu.

## Build, kiểm thử và tài liệu

```powershell
.\invoke-maven.ps1 verify
```

Linux/macOS có thể dùng `bash mvnw verify`. Test dùng database H2 memory riêng.
Build tạo `target/signmate-backend-1.0.0.jar`; khi chạy JAR trực tiếp, phải tự truyền
profile và thông số database qua môi trường vì không có script hỏi mật khẩu.
Profile `prod` yêu cầu `CORS_ALLOWED_ORIGINS`, `DATABASE_URL`,
`DATABASE_USERNAME`, `DATABASE_PASSWORD` đầy đủ.

- [API và payload](docs/API.md)
- [Ví dụ HTTP](docs/requests.http)
- [Kiến trúc](docs/ARCHITECTURE.md)
- [PostgreSQL và pgAdmin](docs/POSTGRESQL.md)
- [Dữ liệu mẫu](docs/MOCK_DATA.md)
- [Chính sách phần thưởng](REWARDS.md)
