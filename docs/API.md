# API SignMate

Base URL: `http://localhost:8080`. JSON UTF-8. Mọi route `/api/**` yêu cầu
`Authorization: Bearer <Firebase ID token>`. Không gửi UID, email hoặc XP từ client để xác định quyền.
Token lấy bằng `await auth.currentUser.getIdToken()`; backend kiểm tra chữ ký RS256, issuer, audience và thời hạn.

## Hồ sơ và thống kê

| Method | URL | Body / query | Kết quả |
|---|---|---|---|
| POST | /api/auth/sync | Không | Tạo hồ sơ từ token nếu chưa có; trả hồ sơ |
| GET | /api/me | Không | Hồ sơ của người đăng nhập |
| PATCH | /api/me | `{name,bio,userType,privacy:{profile,friendList,stats}}` | Hồ sơ đã lưu |
| GET | /api/me/stats | Không | XP, streak, bestStreak, lessonsLearned, rank, xpToday, weeklyXp, weeklyActivity, chapters |
| GET | /api/dashboard | Không | `{user,stats,chapters}` |
| GET | /api/leaderboard | `scope=all|level&limit=1..100` | `{scope,weekStart,entries,currentUser}` |

`userType`: `hearing|deaf`; các giá trị privacy: `public|friends|private`.
PATCH hồ sơ gửi đủ 4 thuộc tính cho phép, không gửi lại toàn bộ response có id/xp/email.
Level số = 1 + floor(XP / 1000). Streak là số ngày liên tiếp có XP được ghi nhận,
tính theo Asia/Ho_Chi_Minh; không tiếp tục hiển thị streak cũ nếu bỏ học quá một ngày.
Bảng xếp hạng tuần bắt đầu thứ Hai, sắp XP tuần giảm dần, rồi XP tổng, rồi UUID;
scope=level lọc cùng level số. Chỉ hiển thị người dùng công khai thống kê.
`stats.rank` là thứ hạng XP tổng, khác thứ hạng XP tuần của leaderboard.
Danh sách leaderboard bị giới hạn 100; chưa có phân trang lịch sử vô hạn.

## Bài học

| Method | URL | Body |
|---|---|---|
| GET | /api/learning-path | Không |
| GET | /api/lessons/{lessonId} | Không |
| POST | /api/lessons/check-answer | `{lessonId,questionId,selectedOptionId,userSessionId}` |
| POST | /api/lessons/finish | `{lessonId,userSessionId}` |
| GET | /api/chapters/{chapterId}/quiz | Không |
| POST | /api/chapters/{chapterId}/quiz/submit | `{userSessionId,answers:{"questionId":"A"}}` |
| GET | /api/chapters/{chapterId}/quiz/result | Không |

- ID chương 1..2, bài học 1..6 khớp frontend hiện có. Tọa độ header, node, quiz và icon được giữ nguyên.
- GET bài học trả `{id,title,chapterId,maxHearts,questions}`; mỗi câu có id cục bộ 1..8,
  title, videoUrl, thumbLabel và options `[{id,key,title,caption,desc,icon}]`.
- GET quiz dùng ID câu hỏi toàn cục. Luôn dùng ID do endpoint trả về, không tự tạo.
- GET không trả khóa đáp án. Check đáp án trả `{correct,correctOptionId,explanation,aiAccuracy:null,
  xpEarned:0,pendingXp,hearts}`. XP chỉ được ghi nhận tại finish.
- `userSessionId` là khóa idempotency cho lần làm bài, tối đa 128 ký tự. Dùng UUID mới khi làm lại.
  Cùng một khóa giữa hai tài khoản vẫn là hai phiên độc lập.
- Mỗi câu chỉ ghi nhận lựa chọn đầu tiên. Gửi lại đúng lựa chọn trả kết quả cũ; thay lựa chọn trả 409.
  Đáp án sai trừ một tim, bắt đầu 5 tim. Hết tim không được trả lời thêm.
- Finish chỉ cho phép khi đã trả lời đủ hoặc hết tim. Điểm = số đúng / tổng số câu từ DB.
  Các trường legacy `correctCount,totalQuestions` vẫn được nhận nhưng không dùng để chấm.
- Từ 70% trở lên: hoàn thành bài và mở bài tiếp theo. Lần đầu vượt qua bài nhận
  `10 * số câu đúng + 50 XP`; học lại không được cộng XP thêm.
- Summary khớp modal frontend: `label,title,score,passed,xp,level,time,timeUnit,timeNote,nextLesson,breakdown`.
- Quiz chỉ mở khi tất cả bài trong chương đã hoàn thành. Cần nộp đúng toàn bộ bộ ID câu hỏi;
  bài mẫu hiện có 24 câu/chương, không hardcode 10 câu như bản frontend mẫu.
- Lần đầu đạt quiz >=70% nhận 100 XP. Kết quả trả `id,chapterId,score,passed,correctCount,
  totalQuestions,xp,createdAt,review`; review lưu bền vững từng đáp án đã chọn.
- Chưa có thời hạn làm quiz phía server; đồng hồ frontend hiển thị thời gian luyện tập.
- Các request ghi điểm khóa hàng người dùng trong transaction để chống cộng XP lặp khi gửi đồng thời.

## Bạn bè và thông báo

| Method | URL | Body / query |
|---|---|---|
| GET | /api/users/search | `q` tối thiểu 2, tối đa 100 ký tự; tối đa 30 kết quả hồ sơ public |
| GET | /api/friends | Bạn bè đã chấp nhận, tối đa 100 |
| GET | /api/friends/requests | Lời mời đang chờ; có direction=incoming/outgoing |
| POST | /api/friends/requests | `{userId:"UUID của đối phương"}` |
| PATCH | /api/friends/requests/{friendshipId} | `{action:"accept"|"reject"}` |
| DELETE | /api/friends/{friendshipId} | Hủy lời mời hoặc xóa quan hệ; 204 |
| GET | /api/notifications | Tối đa 100 thông báo gần nhất của chính mình |
| PATCH | /api/notifications/{id}/read | Đánh dấu đã đọc |

Dùng `friendshipId` để thao tác quan hệ, `id` trong friend card là user ID.
Không kết bạn với chính mình. Mỗi cặp chỉ có một quan hệ.
Chỉ người nhận được chấp nhận/từ chối; hai bên được xóa quan hệ.
Không có endpoint đọc email/hồ sơ riêng tư của người khác.
API thông báo trả `message,createdAt,read`; UI header cũ dùng `title,time` cần ánh xạ khi nối.

## Cuộc gọi, ghép cặp, chat và WebRTC signaling

| Method | URL | Body / query |
|---|---|---|
| GET | /api/calls/topics | Danh sách chủ đề hỗ trợ |
| POST | /api/matching | `{topic:"Gia đình"}` |
| DELETE | /api/matching | Rời hàng đợi, hủy lời mời đang chờ đã được ghép; 204 |
| POST | /api/calls | `{partnerId:"UUID",topic:"Gia đình"}`; yêu cầu đã kết bạn |
| GET | /api/calls | Lịch sử của chính mình; `invitations=true` chỉ lấy lời mời chờ |
| GET | /api/calls/{id} | Trạng thái và partner |
| PATCH | /api/calls/{id} | `{action:"accept"|"reject"}`; chỉ callee |
| POST | /api/calls/{id}/end | Kết thúc hoặc hủy |
| POST | /api/calls/{id}/reviews | `{rating:1..5,comment:"..."}`, tối đa 1000 ký tự |
| POST | /api/calls/{id}/reports | `{reason:"..."}`, tối đa 1000 ký tự |
| POST | /api/calls/{id}/signals | `{type:"offer"|"answer"|"ice",payload:"JSON string"}` |
| GET | /api/calls/{id}/signals | `after=0`; chỉ tín hiệu của đối phương |
| POST | /api/calls/{id}/messages | `{text:"..."}`, tối đa 2000 ký tự |
| GET | /api/calls/{id}/messages | `after=0`; tối đa 100 tin/lần |

Ghép cặp theo cùng một chủ đề, không ghép chính mình hoặc người đang có cuộc gọi.
POST matching trả `{status:"waiting",expiresAt}` hoặc `{status:"matched",call}`.
Client gọi lại mỗi 10–15 giây để giữ hàng đợi (TTL 45 giây). Người chờ trước là caller,
người vào sau là callee; callee chấp nhận để cuộc gọi chuyển sang active.
Khóa DB `match_lock` bảo vệ ghép cặp giữa nhiều instance.
Lời mời hết hạn sau 120 giây, được đánh dấu missed khi đọc/xử lý.
Một user chỉ có một cuộc gọi active hoặc lời mời chưa hết hạn.

Call response có `role,direction,partner,status,topic,createdAt,startedAt,endedAt,durationSeconds,
duration,wasConnected,isFriend`. Lifecycle: invited → active → ended; hoặc rejected/cancelled/missed.
Review chỉ được gửi sau cuộc gọi đã kết nối và kết thúc. Mỗi người một review/cuộc gọi (cập nhật idempotent).
Report được lưu cho xử lý sau; chưa có dashboard điều hành/moderation hay hệ thống tự động xử lý báo cáo.

**Signaling không truyền video**. Client phải tạo RTCPeerConnection, xin quyền camera/mic,
gửi SDP/ICE qua API, poll tín hiệu, gọi setRemoteDescription/addIceCandidate.
Chỉ caller gửi offer, chỉ callee gửi answer; ICE gửi cả hai chiều. Call phải active khi gửi.
`after` là ID lớn nhất đã xử lý; poll 1–2 giây, tiếp tục lấy trang nếu đủ 100 kết quả.
Tối đa 2000 signals và 2000 tin nhắn/cuộc gọi; SDP/ICE payload tối đa 32 KiB.
Chat/signals/review/report chỉ người tham gia được truy cập.
Không log/đưa token vào query URL. Backend chưa cung cấp STUN/TURN hoặc media server.
Phiên active cần client gọi end khi rời; chưa có cơ chế heartbeat tự đóng cuộc gọi active bị mất kết nối.

## Luyện tập AI

| Method | URL | Body |
|---|---|---|
| GET | /api/practice/sessions | Lịch sử của chính mình, tối đa 100 |
| POST | /api/practice/sessions | `{userSessionId,sign:"Xin chào"}` |
| POST | /api/practice/sessions/{id}/finish | Kết thúc, tính durationSeconds phía server |
| POST | /api/practice/analyze | 503: chưa cấu hình dịch vụ nhận diện |

Phiên lưu thời gian và ký hiệu tập luyện. Trả `aiStatus:"not_configured",accuracy:null,xp:0`.
Không nhận điểm AI hoặc XP do browser tự gửi. Cần tích hợp provider nhận diện thật trước khi mở tính năng chấm AI.

## Lỗi

JSON: `{status,code,message}`. 400: payload/validation; 401: token thiếu/sai/hết hạn;
403: điều kiện mở khóa/quyền không phù hợp; 404: tài nguyên không tồn tại hoặc không thuộc người dùng;
409: trạng thái/xung đột, gửi lại khác đáp án, phiên chưa đủ điều kiện; 503: AI chưa cấu hình.
DELETE thành công trả 204 không có body. CORS chỉ chấp nhận origins cấu hình.
Payload có thuộc tính lạ bị từ chối, tránh vô tình cho client cập nhật quyền/XP.

# Lịch hẹn luyện tập

- `GET /api/appointments`: lịch tương lai của tài khoản hiện tại, gồm lời mời nhận/gửi và lịch đã nhận.
- `POST /api/appointments`: `{ "partnerId": "UUID", "startsAt": "2030-06-10T12:30:00Z", "topic": "Gia đình" }`.
- `PATCH /api/appointments/{id}`: `{ "action": "accept" }` hoặc `{ "action": "decline" }`, chỉ người nhận được phản hồi.

Hai tài khoản phải là bạn bè và không chặn nhau. Lịch phải ở tương lai, cách các lịch
đang chờ/đã nhận của cả hai người ít nhất 30 phút. Thời điểm truyền bằng ISO-8601 có
múi giờ; frontend hiển thị theo giờ địa phương. Lịch được lưu trong bảng
`practice_appointments` (migration V19). Khởi động lại backend để Flyway tạo bảng.
Người nhận có thông báo `schedule-request`; người gửi nhận `schedule-response` khi
lời hẹn được xử lý. Frontend tải lại khi focus và mỗi 10 giây trong tab đang hiển thị.

