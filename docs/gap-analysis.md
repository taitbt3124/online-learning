# Phân tích khoảng cách (gap analysis)

Ngày lập: 26/12/2026. Nguồn đối chiếu, theo thứ tự ưu tiên:

1. `04_Online_Learning.docx`: đề cương và tiêu chí chấm (gọi tắt **ĐC**, kèm số mục).
2. `cau-truc-microservice-online-learning (1).md`: thiết kế chi tiết (gọi tắt **TK**, kèm số mục).

Khi hai nguồn khác nhau, ĐC được ưu tiên. Những điểm TK đề xuất nhưng ĐC không bắt buộc được ghi mức P2, trừ khi chúng giúp chấm điểm hoặc giảm rủi ro nêu ở ĐC mục 9.

**Mức ưu tiên**

- **P0**: ĐC bắt buộc mà còn thiếu, hoặc rủi ro ĐC mục 9 đang xảy ra. Ảnh hưởng trực tiếp tới điểm.
- **P1**: lệch thiết kế ở điểm quan trọng, hoặc cần có để demo theo ĐC mục 8.
- **P2**: tinh chỉnh, mở rộng, hoặc chỉ TK yêu cầu.

## 0. Hiện trạng đã kiểm chứng

Các lệnh dưới đây chạy trên máy local ngày 26/12/2026, với cây làm việc hiện tại (bản tách module chưa commit, đang ở trạng thái staged).

| Lệnh | Kết quả |
|---|---|
| `./gradlew clean build --no-daemon` | Thành công. Có **6 unit test**, tất cả thuộc `assessment-service` (`GradingTest`, `InputRulesTest`, `QuizGradingTest`). Năm service còn lại không có test. |
| `docker compose up -d --build --wait` | Thành công. 6 service healthy, cùng postgres, rabbit, gateway, prometheus và grafana. |
| `python3 scripts/smoke.py` | Đạt |
| `python3 scripts/business_cases.py` | Đạt 6/6 (TC01–TC06) |
| `python3 scripts/extended_flow.py` | Đạt |

Kiểm tra thêm bằng tay trên stack đang chạy:

| Kiểm tra | Kết quả thực tế | Đánh giá |
|---|---|---|
| `id` trong container `course` | `uid=0(root)` | Sai ĐC 7.4 (non-root) |
| `POST /api/user {"role":"ADMIN"}` khi không đăng nhập | `200`, tạo được ADMIN | Lỗ hổng phân quyền (ĐC 9) |
| Ghi danh khóa DRAFT | `400` | TK yêu cầu `409` |
| Publish khóa không có bài học | `400` | TK yêu cầu `422` |
| Ghi danh khóa không tồn tại | `404` | Đúng |
| Dừng `course`, rồi ghi danh | `503` sau khoảng 3 giây | Có timeout, chưa có retry |
| Header `X-Correlation-ID` qua gateway | Có, do service sinh ra | Gateway chưa sinh và chưa ghi log |
| Tài liệu của bài học mẫu | `[]` | Bài mẫu vi phạm quy tắc "mỗi bài có ít nhất một tài liệu" |
| Queue RabbitMQ | Queue cũ `learning.notifications` còn **65 message** không có consumer | Rác từ phiên bản trước, cần dọn |
| Prometheus | 6 target `up`, chỉ có rule `LearningServiceDown` | Thiếu cảnh báo tỷ lệ lỗi và metrics hạ tầng |
| Log | `timestamp level service correlation`, dạng text | Đủ trường, nhưng không phải JSON nên stack trace nhiều dòng sẽ bị tách |

Phần đang chạy tốt và nên giữ: module Gradle `libs/` và `services/`; database riêng cho mỗi service; outbox có publisher confirm; DLQ cho 2 consumer; idempotency khi ghi danh, cập nhật tiến độ và nộp bài (khóa chính, `ON CONFLICT`, advisory lock, `Idempotency-Key`); multipart upload có dọn file khi rollback; Correlation ID truyền qua REST và event; dashboard Grafana có 6 panel; các script E2E.

## 1. Bảng yêu cầu

### 1.1 Kiến trúc và chức năng

| # | Yêu cầu | Trạng thái | File liên quan | Ưu tiên |
|---|---|---|---|---|
| A1 | 6 microservice đúng trách nhiệm (ĐC 3) | **Đã có** | `services/*-service` | – |
| A2 | Mỗi service quản lý dữ liệu riêng (ĐC 5) | **Có một phần**: mỗi service một database, nhưng dùng chung user `learning`, nên service nào cũng kết nối được database của service khác | `infra/postgres/init.sql`, `compose.yml` | P1 |
| A3 | Gateway (ĐC 5: Nginx hoặc Spring Cloud Gateway) | **Đã có** Nginx. TK chọn Spring Cloud Gateway, nhưng ĐC chấp nhận Nginx | `infra/nginx/default.conf` | – |
| A4 | Tiền tố `/api/v1` và route theo resource (TK 4, 11.0) | **Sai**: đang dùng `/api/<service>/...`, ví dụ `/api/course`, `/api/enrollment/{user}/{course}` | Controller trong `services/*`, `default.conf`, `web/app.js`, `scripts/*.py` | P1 |
| A5 | Đăng ký, đăng nhập, JWT, refresh và logout (TK 4.1, 12.1) | **Thiếu hoàn toàn**: `users(id,name,role)`, không có email hay mật khẩu | `services/user-service/*` | **P0** |
| A6 | Phân quyền STUDENT/INSTRUCTOR/ADMIN và kiểm tra chủ khóa (ĐC 9, TK 13) | **Thiếu**: `userId` lấy từ body hoặc path, ai cũng tạo được khóa, publish, chấm bài, tạo ADMIN | Mọi controller | **P0** |
| A7 | Tên role (TK: `INSTRUCTOR`) | **Sai**: đang dùng `TEACHER` | `Users.java`, `DemoData.java`, `web/app.js` | P1 (đi cùng A5) |
| A8 | Tạo khóa, chương, bài học và publish (ĐC 4.1) | **Đã có**. Thiếu kiểm tra mỗi bài có tài liệu khi publish. Thiếu sửa và xóa khóa hoặc bài, `GET /courses/mine` | `Courses.java` | P1 (kiểm tra publish), P2 (CRUD) |
| A9 | Ghi danh, hủy, ghi danh lại (ĐC 3, 4.2) | **Đã có**, idempotent nhờ `PK(user_id,course_id)`. Thiếu cột `version` và id riêng cho bản ghi | `Enrollment.java`, `schema-enrollment.sql` | P1 |
| A10 | Cập nhật tiến độ, hoàn thành khóa (ĐC 4.3) | **Đã có**: PK chặn ghi lặp, advisory lock, `course_completions` chống phát event hai lần | `Progress.java` | – |
| A11 | Quiz trắc nghiệm và tự luận, chấm, phát event kết quả (ĐC 4.4) | **Đã có**. Điểm tối đa cố định 100 mỗi câu (TK có `max_score`), không cho chấm lại, không kiểm tra người chấm | `Quizzes.java` | P1 (quyền), P2 (`max_score`, chấm lại) |
| A12 | Hai mô hình assessment song song | **Thừa**: `Assessment.java` (bảng `assessments/results`) cạnh `Quizzes.java`. `smoke.py` và `business_cases.py` vẫn dùng mô hình cũ | `Assessment.java`, `DemoData.java`, `scripts/` | P1 |
| A13 | Notification: xem và đánh dấu đã đọc (ĐC 3) | **Đã có**, user lấy từ query param | `Notifications.java` | P1 (đi cùng A6) |
| A14 | Tài liệu bài học: URL ký HMAC, stream, Range, kiểm tra magic byte (TK 14) | **Thiếu**: chỉ lưu file và metadata, chưa xem hay tải được | `Courses.java` | P2 |
| A15 | Dữ liệu sao chép dựng từ event: `course_lessons`, `active_enrollments`, `published_courses` (TK 4.4, 4.5) | **Thiếu**: Progress và Assessment gọi REST sang Enrollment và Course ở mỗi request | `Progress.java`, `Quizzes.java`, `Assessment.java` | P1 |
| A16 | Quản lý schema bằng Flyway (TK 3, 6) | **Khác**: dùng `spring.sql.init` cùng `ALTER ... IF NOT EXISTS`. Vẫn chạy được | `schema-*.sql` | P2 |
| A17 | Phân lớp `api/application/domain`, controller không gọi repository (TK 3) | **Khác**: controller dùng JdbcTemplate trực tiếp (trừ Course và Quiz đã có lớp Service) | `services/*` | P2 (chỉ tách khi đã phải sửa file) |
| A18 | Seed dữ liệu demo | Khóa mẫu `PUBLISHED` nhưng bài mẫu không có tài liệu. Cột `status` mặc định `'PUBLISHED'` | `DemoData.java` (course), `schema-course.sql` | P1 |

### 1.2 DevOps

| # | Yêu cầu | Trạng thái | File liên quan | Ưu tiên |
|---|---|---|---|---|
| D1 | Monorepo, README, quy tắc commit, hướng dẫn chạy local (ĐC 7.1) | **Có một phần**: có README và CONTRIBUTING. Thiếu PR template, hướng dẫn branch protection và lý do chọn monorepo | `README.md`, `CONTRIBUTING.md` | P1 |
| D2 | Dockerfile multi-stage, **non-root** (ĐC 7.4) | **Có một phần**: có multi-stage nhưng chạy root, không tách layer, mỗi image build lại cả 6 service | `Dockerfile` | **P0** |
| D3 | Compose: network, volume, healthcheck, restart (ĐC 7.4) | **Có một phần**: chỉ có network mặc định. Gateway, prometheus và grafana không có healthcheck hay restart. Gateway `depends_on` không chờ healthy | `compose.yml` | P0 |
| D4 | Giới hạn tài nguyên (ĐC 7.4) | **Thiếu** `mem_limit`/`cpus`. Chỉ có `-Xmx256m` | `compose.yml` | P1 |
| D5 | Secret từ môi trường, không có mặc định trong Git (ĐC 5, 9) | **Có một phần**: `${POSTGRES_PASSWORD:-learning}` và `application.yml` có mặc định `learning`. Grafana dùng admin/admin | `compose.yml`, `application.yml`, `.env.example` | P0 |
| D6 | CI chạy khi có PR và push main, build và unit test (ĐC 7.2) | **Đã có** | `.github/workflows/ci.yml` | – |
| D7 | Integration test trong CI (ĐC 7.2, 7.7) | **Thiếu** test Gradle. Chỉ có script Python chạy trên Compose | `ci.yml`, `services/*/src/test` | P0 |
| D8 | Quality check (ĐC 7.2) | **Thiếu** Checkstyle, Spotless, SpotBugs, JaCoCo | `build.gradle.kts` | P0 |
| D9 | Build image và quét Trivy (ĐC 7.2) | **Có một phần**: có `docker compose build`, chưa quét Trivy | `ci.yml` | P0 |
| D10 | Lưu artifact kiểm thử (ĐC 7.2) | **Có một phần**: có test report. Thiếu log script E2E, báo cáo Trivy, coverage | `ci.yml` | P1 |
| D11 | Tag image bất biến theo SHA, push GHCR (ĐC 7.3) | **Thiếu**: chưa có `cd.yml`, chưa push | `.github/workflows/` | **P0** |
| D12 | Deploy tự động lên Linux server qua SSH (ĐC 7.3) | **Thiếu** | – | **P0** |
| D13 | Health check và smoke test sau deploy (ĐC 7.3) | **Có một phần**: `deploy.sh` có `up --wait` và `smoke.py`. Smoke dùng API cũ và id cố định | `scripts/deploy.sh`, `scripts/smoke.py` | P0 |
| D14 | Tự rollback về image trước (ĐC 7.3) | **Có một phần**: chỉ rollback khi truyền tay `PREVIOUS_TAG`, không lưu tag đang chạy. `rollback.sh` gọi `deploy.sh` không kèm tag dự phòng | `scripts/deploy.sh`, `scripts/rollback.sh` | **P0** |
| D15 | Prometheus scrape service và hạ tầng (ĐC 7.5) | **Có một phần**: 6 service. Chưa scrape RabbitMQ, PostgreSQL, node | `infra/prometheus/prometheus.yml` | P1 |
| D16 | Grafana có dashboard tổng quan và dashboard theo service (ĐC 7.5) | **Có một phần**: 1 dashboard 6 panel, không có biến chọn service, chưa có error rate theo % | `infra/grafana/dashboards/learning.json` | P1 |
| D17 | Cảnh báo service down hoặc tỷ lệ lỗi (ĐC 7.5) | **Có một phần**: có `up == 0`. Thiếu rule 5xx > 5% | `infra/prometheus/alerts.yml` | P1 |
| D18 | EFK: Fluent Bit, Elasticsearch, Kibana (ĐC 7.6) | **Đã có** trong profile `logs`. Chưa chạy lại sau khi tách module (`reports/verification.md`) | `compose.yml`, `infra/fluent-bit/*` | P1 (kiểm chứng) |
| D19 | Log chuẩn hóa, tra được theo service, level, correlation (ĐC 7.6) | **Có một phần**: log text tách bằng regex. Consumer `CompletionListener` không đặt MDC. Gateway không ghi log | `application.yml`, `parsers.conf`, `CompletionListener.java`, `default.conf` | P1 |
| D20 | Timeout và retry có giới hạn (ĐC 7.7) | **Có một phần**: timeout 3s/5s, chưa có retry cho REST. Consumer có retry 3 lần | `WebInfrastructure.java` | P0 |
| D21 | Unit test logic trọng yếu (ĐC 7.7) | **Có một phần**: chỉ phần chấm điểm | `services/*/src/test` | P0 |
| D22 | Kịch bản lỗi, khôi phục, rollback có minh chứng (ĐC 7.7, 8) | **Thiếu** | `docs/`, `scripts/` | P0 |
| D23 | Postman collection (ĐC 6) | **Thiếu** | – | P2 |
| D24 | Tài liệu: runbook, business flows, evidence (ĐC 10, TK 2) | **Thiếu** `runbook.md`, `business-flows.md`, `docs/evidence/` | `docs/` | P1 |
| D25 | Artifact cũ trong repo | `reports/unit-tests`, `reports/junit` sinh từ cấu trúc cũ (`src/`), không còn đúng | `reports/` | P2 |

## 2. Đối chiếu chi tiết với thiết kế

### 2.1 API

| TK (sau `/api/v1`) | Hiện tại | Ghi chú |
|---|---|---|
| `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | Không có | P0 |
| `GET /users/me`, `PATCH /users/{id}/role`, `PATCH /users/{id}/status`, `GET /users` | `GET/POST /api/user`, `GET /api/user/{id}` (mở, không xác thực) | `POST /api/user` phải bỏ, thay bằng register |
| `GET /.well-known/jwks.json` | Không có | |
| `POST /courses`, `GET /courses`, `GET /courses/{id}` | `/api/course` (body chứa `instructor`) | Instructor phải lấy từ JWT |
| `POST /courses/{id}/chapters` | `/api/course/{id}/chapters` | Giữ logic |
| `POST /chapters/{id}/lessons` (multipart) | `POST /api/course/{id}/lessons` (multipart, `chapterId` tùy chọn) | Giữ logic, đổi route |
| `POST /courses/{id}/publish` | `/api/course/{id}/publish` | Thêm kiểm tra tài liệu, trả 422 |
| `GET /lessons/{id}`, `GET /materials/{id}/url`, `GET /files/{id}` | Chỉ `GET .../lessons/{lesson}/materials` (metadata) | P2 |
| `POST /enrollments`, `DELETE /enrollments/{id}`, `GET /enrollments/me` | `POST /api/enrollment`, `DELETE /api/enrollment/{user}/{course}`, `GET /api/enrollment/student/{id}` | Cần id cho bản ghi ghi danh |
| `GET /enrollments/courses/{courseId}` | `GET /api/enrollment/course/{id}` (mở) | Chỉ chủ khóa hoặc admin |
| `PUT /progress/lessons/{lessonId}/complete` | `POST /api/progress` body `{userId,courseId,lessonId}` | `courseId` phải suy ra từ projection |
| `GET /progress/courses/{courseId}` | `GET /api/progress/{user}/courses/{course}` | |
| `GET /progress/courses/{courseId}/report` | `GET /api/progress/courses/{id}/stats` (mở) | |
| `POST /quizzes`, `GET /quizzes/{id}`, `GET /quizzes?courseId=` | `/api/assessment/quizzes...` | Thêm kiểm tra chủ khóa |
| `POST /quizzes/{id}/submissions` + `Idempotency-Key` | Đã có, `studentId` trong body | Lấy `studentId` từ JWT |
| `GET /submissions/me` | `GET /api/assessment/submissions/student/{id}` | |
| `GET /quizzes/{id}/submissions`, `GET /submissions/{id}`, `PUT /submissions/{id}/grade` | `GET .../submissions/pending`, `GET .../submissions/{id}/essays`, `PATCH .../submissions/{id}/essays/{question}` | Giữ cách chấm từng câu, thêm route tương đương |
| `GET /notifications/me`, `PATCH /notifications/{id}/read` | `GET /api/notification/{user}`, `PATCH /api/notification/{id}/read?user=` | |
| (không có trong TK) | `POST /api/assessment`, `POST /api/assessment/{id}/submit`, `GET /api/assessment/course/{c}` | Mô hình cũ, cần bỏ (A12) |

### 2.2 Mã lỗi

`DependencyErrors` đã trả `ProblemDetail` (RFC 7807), nhưng `ApiSupport.require` luôn trả **400**. Vì vậy các lỗi nghiệp vụ đều thành 400.

| Tình huống (TK) | TK | Hiện tại |
|---|---|---|
| Email đăng ký trùng | 409 | Không có chức năng |
| Sai mật khẩu, tài khoản bị khóa, refresh token đã thu hồi | 401 | Không có |
| Gọi API khi thiếu hoặc sai token | 401 | Không chặn (200) |
| Sai role, không phải chủ khóa, không phải bản ghi của mình | 403 | Không chặn (200) |
| Ghi danh: khóa không tồn tại | 404 | 404 ✓ |
| Ghi danh: khóa chưa publish | 409 | **400** |
| Ghi danh: đã ghi danh / mới | 200 / 201 | 200 / **200** |
| Ghi danh: Course Service lỗi sau retry | 503 | 503 ✓ (không retry) |
| Hủy ghi danh khóa đã hoàn thành | 409 | 409 ✓ |
| Hủy ghi danh thành công | 204 | **200** kèm body |
| Tiến độ: bài học không tồn tại | 404 | **400** |
| Tiến độ: chưa ghi danh | 403 | **400** |
| Publish: chưa có bài, hoặc có bài thiếu tài liệu | 422 | **400**, không kiểm tra tài liệu |
| Thêm bài khi khóa đã publish | 409 | 409 ✓ |
| Bài học thiếu file / sai định dạng / quá dung lượng | 422 / 415 / 413 | **400 / 400** / chưa kiểm chứng |
| Nộp bài: chưa ghi danh hoặc không phải STUDENT | 403 | **400** / không chặn |
| Nộp bài: key đã dùng, cùng nội dung | 200 kèm kết quả cũ | 200 ✓ |
| Nộp bài: key đã dùng, khác nội dung | 409 | 409 ✓ |
| Nộp bài lần đầu | 201 | **200** |
| Chấm điểm vượt mức tối đa | 400 | 400 ✓ |
| Đánh dấu đọc thông báo của người khác | 404 | 404 ✓ |
| Vi phạm UNIQUE khi ghi đồng thời | đọc lại bản ghi / 409 | Không bắt `DataIntegrityViolationException`, sẽ thành 500 |

### 2.3 Phân quyền (TK 13)

Hiện tại **không ô nào được kiểm tra**: không có Spring Security, không có token, danh tính lấy từ request. Đây là rủi ro số 1 ở ĐC mục 9.

| Chức năng | STUDENT | INSTRUCTOR | ADMIN | Hiện tại |
|---|:-:|:-:|:-:|---|
| Ghi danh, hủy, khóa của tôi | Có | Không | Không | Ai cũng làm được, cho bất kỳ `userId` |
| Học xong bài, xem tiến độ cá nhân | Có | Không | Không | Như trên |
| Làm quiz, xem điểm | Có | Không | Không | Như trên |
| Xem bài học và tài liệu | Khóa đã ghi danh | Khóa của mình | Mọi khóa | `GET /lessons` trả cả nội dung cho mọi người |
| Tạo, sửa, publish khóa, tạo quiz | Không | Khóa của mình | Không | Ai cũng làm được |
| Danh sách lớp, tiến độ cả lớp | Không | Khóa của mình | Mọi khóa | Mở |
| Chấm bài | Không | Khóa của mình | Mọi khóa | Mở |
| Quản lý tài khoản | Không | Không | Có | Mở, tự tạo được ADMIN |

TK yêu cầu "có test cho từng ô Không". Hiện có 0 test.

### 2.4 Event

| Mục | TK (mục 5) | Hiện tại | Ưu tiên |
|---|---|---|---|
| Exchange | `learning.events` (topic) | Giống ✓ | – |
| Định dạng | JSON envelope `{eventId,type,occurredAt,correlationId,payload}` | Chuỗi phân tách bằng `\|`: `eventId\|userId\|correlationId\|message\|subjectId` | P1 |
| `course.published` | course → enrollment, progress, assessment | **Không có** | P1 |
| `enrollment.created` / `.cancelled` (kèm `version`) | enrollment → course, progress, assessment, notification | `learning.enrolled` / `learning.cancelled`, không có `version`, chỉ notification nhận | P1 |
| `course.completed` | progress → enrollment, notification | `learning.completed` ✓ (tên khác) | P1 (đổi tên) |
| `assessment.submitted` | assessment → notification (báo giáo viên) | **Không có** | P1 |
| `assessment.graded` | assessment → notification | `learning.result` ✓ (tên khác) | P1 (đổi tên) |
| Queue riêng mỗi consumer, kèm `<queue>.dlq` | | Có 2 queue (`learning.notifications.v2`, `learning.enrollment.completions.v2`) và 2 DLQ. Mọi service khai báo cả hai queue vì cấu hình nằm trong thư viện chung | P1 |
| Khai báo sẵn queue (`definitions.json`) | | Khai báo khi service khởi động. Queue cũ `learning.notifications` còn 65 message | P2 (dọn queue cũ: P1) |
| Sai thứ tự | Bỏ qua event có `version` cũ hơn | Không xử lý | P1 |

### 2.5 Outbox và DLQ

| Mục | TK | Hiện tại | Đánh giá |
|---|---|---|---|
| Ghi nghiệp vụ và event cùng transaction | Có | `EventPublisher.publish` dùng chung `JdbcTemplate` trong `@Transactional` ✓ | Đạt. Riêng `QuizService.create` không phát event, không ảnh hưởng |
| Bảng outbox | `id,type,payload,correlation_id,created_at,sent_at` | `id,routing_key,payload,created_at,sent_at`. Correlation nằm trong payload | Thiếu cột, P1 |
| Publisher confirm | Có | `publisher-confirm-type: simple`, `waitForConfirmsOrDie(5000)` ✓ | Đạt |
| `mandatory` và xử lý message bị trả về | Có, không đánh dấu đã gửi nếu bị trả về | **Không có**: message không định tuyến được vẫn bị đánh dấu `sent_at` | **Mất event**, P1 |
| Relay theo lô | | Lấy 20 dòng `FOR UPDATE SKIP LOCKED` trong một transaction. Lỗi ở dòng thứ k làm rollback cả lô, các dòng trước đó gửi lại → trùng, chấp nhận được vì consumer idempotent | Ghi chú trong tài liệu |
| Bảng `processed_events` dùng chung | Có | Notification dùng `event_id` làm PK của `notifications` ✓. `CompletionListener` không lưu, chỉ dựa vào `UPDATE` vốn idempotent | P1 (chuẩn hóa) |
| Retry consumer | 3 lần, có backoff, rồi DLQ | `max-attempts: 3`, `initial-interval 1s`, `multiplier 2`, `default-requeue-rejected: false`, DLX `""` → `<queue>.dlq` ✓ | Đạt về cấu hình. **Chưa có test hay minh chứng** |
| Gửi lại từ DLQ | Có quy trình | Không có script hay runbook | P1 |
| Metrics outbox và DLQ | (không bắt buộc) | Không có | P2, giúp phần Monitoring |

### 2.6 Idempotency

| Thao tác | Cơ chế hiện tại | Đánh giá |
|---|---|---|
| Ghi danh lặp | `INSERT ... ON CONFLICT (user_id,course_id) DO UPDATE ... WHERE NOT active`, chỉ phát event khi có thay đổi | Đạt. Thiếu `version` và mã 201/200 |
| Hủy lặp | `UPDATE ... WHERE active`, chỉ phát event khi có thay đổi | Đạt |
| Hoàn thành bài lặp (ĐC 9: tiến độ bị ghi lặp) | `PK(user_id,lesson_id)` + `ON CONFLICT DO NOTHING` | Đạt (TC03) |
| Hai bài cuối gửi đồng thời | `pg_advisory_xact_lock` + `course_completions` PK | Đạt. TK đề xuất `SELECT ... FOR UPDATE`, cách hiện tại tương đương |
| Nộp bài lặp (ĐC 9: kết quả không nhất quán) | `Idempotency-Key` UUID, `UNIQUE(student_id,request_id)`, advisory lock, so sánh nội dung → 409 | Đạt. `studentId` lấy từ body nên vẫn giả mạo được |
| Consumer nhận lặp | Notification: PK `event_id`. Enrollment: `UPDATE` idempotent | Đạt một phần (A, 2.5) |
| Publish lặp | Trả về khóa, không làm gì thêm | Đạt. Khi có `course.published` phải giữ "không phát lại event" |

## 3. Đối chiếu 10 hạng mục chấm điểm (ĐC 11)

Cột "ước lượng" là đánh giá chủ quan dựa trên những gì có thể chứng minh **ngay lúc này**.

| Hạng mục (điểm) | Đã có, có thể chứng minh | Minh chứng còn thiếu | Ước lượng |
|---|---|---|---|
| 1. Kiến trúc Microservices (10) | 6 service, database riêng, `docs/architecture.md` có flowchart và sequence | Sơ đồ triển khai (GitHub → GHCR → VPS, observability); ranh giới dữ liệu khi dùng chung user DB; bảng quyết định kỹ thuật (Nginx thay SCG, REST và event); hợp đồng event theo TK; projection thay vì gọi REST dây chuyền | 6/10 |
| 2. Chức năng ứng dụng (10) | Luồng ĐC 4.1–4.4 chạy qua `extended_flow.py`; xử lý lặp | Đăng nhập và phân quyền; mã lỗi đúng nghĩa (403/409/422); kiểm tra tài liệu khi publish; giao diện theo role | 5/10 |
| 3. Docker và Compose (10) | Multi-stage, volume, healthcheck cho service ứng dụng, restart | Non-root; network tách tầng; healthcheck cho gateway và observability; giới hạn tài nguyên; secret không có mặc định; image nhỏ, build từng service | 6/10 |
| 4. CI Pipeline (10) | Build, unit test, Compose E2E, upload test report | Integration test (Testcontainers); quality check; Trivy; build image theo matrix; **ảnh PR bị chặn khi cố ý làm hỏng test** | 4/10 |
| 5. CD và triển khai (15) | `deploy.sh`, `rollback.sh` chạy được ở local | `cd.yml`; push GHCR tag SHA; deploy SSH; smoke sau deploy; tự rollback; **link GHCR, log workflow deploy, minh chứng rollback** | 2/15 |
| 6. Monitoring (10) | Prometheus scrape 6 service, 1 dashboard, alert service down | Dashboard theo service; error rate %; JVM chi tiết; metrics hạ tầng; rule 5xx; **ảnh Grafana thay đổi khi có request thật, ảnh alert firing** | 5/10 |
| 7. Logging (10) | Log có timestamp, level, service, correlation; EFK trong profile | Log JSON; correlation ở gateway và mọi consumer; data view Kibana dựng sẵn; **ảnh Kibana tra một Correlation ID ra log của nhiều service** | 5/10 |
| 8. Testing, Security, Resilience (10) | 6 unit test, timeout, DLQ, idempotency | Unit test cho enrollment, progress, course, auth; integration test; test phân quyền; Trivy; retry; kịch bản service chết và khôi phục; secret | 3/10 |
| 9. Tài liệu (5) | README, api, architecture, events, deployment | Hướng dẫn tái triển khai lên server; runbook; xử lý lỗi; API v1 kèm mã lỗi và quyền | 3/5 |
| 10. Demo và bảo vệ (10) | Chạy được luồng local | Kịch bản demo cho 6 tình huống ĐC 8, thư mục `docs/evidence/` | 3/10 |

### Minh chứng cho 6 kịch bản demo bắt buộc (ĐC 8)

| Kịch bản | Hiện trạng | Cần làm | Ai làm |
|---|---|---|---|
| 1. PR → CI tự build/test; cố ý làm hỏng test để CI chặn | CI có, chưa có repo GitHub và branch protection | Tạo PR trên GitHub, chụp lần đỏ và lần xanh | Bạn (cần repo, nhánh demo tạm. Tôi chỉ commit trên main theo yêu cầu) |
| 2. Merge → image tag SHA lên GHCR → deploy server | Chưa có | `cd.yml`, server, secrets | Tôi viết workflow và script. Bạn cấp VPS và secrets |
| 3. Gửi request → metrics thay đổi trên Grafana | Dashboard có | Script tạo tải, ảnh trước và sau | Tôi viết script, bạn chụp ảnh |
| 4. Tìm log theo Correlation ID trên Kibana | EFK có, chưa kiểm chứng lại | Log JSON, data view, hướng dẫn tra | Tôi |
| 5. Service ngừng → cảnh báo → phân tích → khôi phục | Có alert down | Script mô phỏng, runbook, ảnh | Tôi viết script, bạn chụp ảnh |
| 6. Deploy bản lỗi có kiểm soát → rollback | Chưa có | Cờ tạo bản lỗi, `deploy.sh` tự rollback, log | Tôi |

## 4. Kế hoạch sửa

Nguyên tắc:

- Làm trên `main`. Mỗi bước là một commit nhỏ, build và test phải xanh trước khi commit. Không `git push` cho tới khi bạn yêu cầu.
- Giữ cấu trúc `libs/`, `services/`, `infra/`, `scripts/`, `docs/`. Không chuyển sang `deploy/` như TK, vì `infra/` và `scripts/` đã đáp ứng cùng mục đích.
- Giữ JdbcTemplate, Nginx và Spring Boot 3.4.x. Chỉ tách lớp Service khỏi controller ở những file phải sửa.
- Không xóa bảng hay cột trong database để rollback image luôn tương thích (TK 7).
- Test viết cùng bước sửa code, không dồn về cuối.

Cách kiểm chứng chung cho mọi bước có sửa code (gọi tắt **[V]**):
`./gradlew build` xanh → `docker compose up -d --build --wait` healthy → các script E2E trong `scripts/` đạt.

### Giai đoạn 0: Chốt nền

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 0.1 | Commit bản tách module đang staged làm mốc (kèm `docs/gap-analysis.md`) | [V] (đã chạy ngày 26/12) |
| 0.2 | Xóa `reports/unit-tests`, `reports/junit` cũ. Dọn queue `learning.notifications` bằng ghi chú trong runbook (không xóa tự động) | `git status` sạch, build xanh |

### Giai đoạn 1: Container và cấu hình (Docker 10đ, P0)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 1.1 | `Dockerfile`: build riêng `:services:${SERVICE}-service:bootJar`, tách layer, tạo user `app` (uid 10001), thêm `USER app`, tạo sẵn thư mục `/var/lib/learning/materials` và `/var/log/learning` thuộc `app` | `docker compose exec course id` → `uid=10001`; [V]; upload bài học vẫn chạy (`extended_flow.py`) |
| 1.2 | `compose.yml`: network `edge` (gateway), `backend`, `observability`; `mem_limit`/`cpus`; healthcheck và `restart` cho gateway, prometheus, grafana; gateway `depends_on: service_healthy` | `docker compose config -q`; `docker inspect` thấy giới hạn; [V] |
| 1.3 | Secret: bỏ mặc định mật khẩu trong `compose.yml` và `application.yml` (`${VAR:?}`), `.env.example` dùng giá trị giả `change-me`, Grafana lấy mật khẩu admin từ env | Thiếu `.env` thì Compose báo lỗi rõ ràng; `grep -R "learning" application.yml` không còn mật khẩu |
| 1.4 | PostgreSQL: mỗi service một user và mật khẩu, `REVOKE CONNECT ... FROM PUBLIC` (script init đọc từ env) | `psql -U course_user -d userdb` bị từ chối; [V] |

### Giai đoạn 2: Xác thực và phân quyền (Chức năng, Security, P0)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 2.1 | User Service: thêm cột `email, password_hash, enabled` (cột mới, không xóa cột cũ), bảng `refresh_tokens`; `POST /api/v1/auth/register\|login\|refresh\|logout`, `GET /users/me`; BCrypt; JWT RS256 (khóa lấy từ env, sinh tạm khi chạy dev); `/.well-known/jwks.json`; seed ADMIN từ env; đổi `TEACHER` → `INSTRUCTOR` (migrate dữ liệu) | Unit test `AuthService` (trùng email 409, sai mật khẩu 401, refresh đã thu hồi 401); curl đăng ký, đăng nhập, gọi jwks |
| 2.2 | `common-web`: `SecurityConfig` dùng chung (resource server, `jwk-set-uri`, map claim `role`), mở `/actuator/health/**` và `/actuator/prometheus`; helper `CurrentUser` | Thiếu token → 401; healthcheck và Prometheus vẫn `up` |
| 2.3 | Course: instructor lấy từ `sub`, `@PreAuthorize`, kiểm tra chủ khóa; `GET /courses` ẩn DRAFT với người không phải chủ khóa | Test `@WebMvcTest` cho các ô "Không" của Course; [V] |
| 2.4 | Enrollment, Progress, Assessment, Notification: bỏ `userId`/`studentId` khỏi body và path, lấy từ JWT; role theo TK 13; chủ khóa khi chấm bài và xem lớp | Test quyền cho từng service; script `authz_cases.py` gọi API bằng token sai role → 403 |
| 2.5 | Web UI: màn đăng nhập và đăng ký, lưu token, gửi header `Authorization`, menu theo role. Bỏ "Hồ sơ demo" | Thử tay trên trình duyệt cả 3 role; smoke đạt |

Bước 2.3–2.5 đi cùng việc đổi route sang `/api/v1` (Giai đoạn 3.3) để chỉ sửa chữ ký API một lần.

### Giai đoạn 3: API và mã lỗi (Chức năng, P0–P1)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 3.1 | `common-web`: thêm `NotFound`, `Forbidden`, `Conflict`, `BusinessRule` (422), `DependencyDown` (503); map `DataIntegrityViolation` → 409, `MaxUploadSize` → 413, `MissingRequestHeader` → 400; `ProblemDetail` kèm `correlationId` | Unit test cho `@RestControllerAdvice` |
| 3.2 | Sửa mã lỗi theo bảng 2.2: enroll 201/200/409, cancel 204, progress 404/403, publish 422 (kiểm tra có bài và mỗi bài có tài liệu), submit 201. Seed bài mẫu có một file PDF nhỏ | `business_cases.py` mở rộng, kiểm tra đúng từng mã |
| 3.3 | Route `/api/v1/...` theo TK 11.0 trong controller và Nginx; cập nhật `web/app.js` và `scripts/` | Gọi mọi route trong `docs/api.md` qua gateway; [V] |
| 3.4 | Bỏ mô hình assessment cũ (`Assessment.java`, `/submit`), chuyển `smoke.py` sang quiz. Giữ bảng cũ trong DB | [V]; `grep -R "/submit"` rỗng |

### Giai đoạn 4: Event, outbox, DLQ (Kiến trúc, Resilience, P1)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 4.1 | `common-messaging`: `EventEnvelope` JSON, `OutboxWriter.append(type,payload)`; outbox thêm cột `type`, `correlation_id`; relay bật `mandatory`, message bị trả về thì không đánh dấu đã gửi; `ProcessedEventStore` (bảng `processed_events`); listener đặt MDC từ envelope | Unit test serialize; integration test Testcontainers RabbitMQ: confirm, message bị trả về, consumer nhận lặp |
| 4.2 | Đổi routing key theo TK; mỗi service chỉ khai báo queue của mình, kèm `.dlq` | `rabbitmqctl list_bindings` khớp bảng TK 5 |
| 4.3 | Phát `course.published` (kèm `lessonIds`), `enrollment.created/cancelled` (kèm `version`, thêm cột `version`), `course.completed`, `assessment.submitted`, `assessment.graded` | Integration test cho từng publisher; `extended_flow.py` đạt |
| 4.4 | Projection: Progress (`course_lessons`, `active_enrollments`), Assessment (`published_courses`, `active_enrollments`), bỏ qua `version` cũ. Bỏ REST Progress → Enrollment/Course và Assessment → Enrollment/Course. Giữ REST Enrollment → Course (theo TK) | Dừng `enrollment`, Progress vẫn ghi nhận được bài học; test event đến sai thứ tự |
| 4.5 | Notification nhận đủ 5 loại event, `assessment.submitted` báo giáo viên | `extended_flow.py` kiểm tra thông báo của giáo viên |
| 4.6 | Minh chứng DLQ: script gửi message hỏng → vào `.dlq` sau 3 lần thử; runbook hướng dẫn gửi lại | Script `dlq_demo.sh` in số message trong DLQ |

### Giai đoạn 5: Resilience (P0–P1)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 5.1 | `RestClient` timeout 2s/3s và retry có giới hạn (3 lần, backoff, chỉ với GET khi lỗi IO hoặc 5xx) | Unit test với `MockRestServiceServer`; dừng `course` → 503 sau khoảng 3 lần thử, log ghi số lần |
| 5.2 | `server.shutdown: graceful`, readiness dùng trong healthcheck | `docker compose restart enrollment` không làm rơi request đang chạy |
| 5.3 | Script `scripts/chaos.sh`: dừng một service, chờ alert, gọi API, khởi động lại, gọi lại | Chạy script, kết quả đúng mong đợi |

### Giai đoạn 6: Test (Testing 10đ, P0)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 6.1 | Unit test JUnit 5 và Mockito cho Enrollment (ghi danh lại, hủy khóa đã hoàn thành), Progress (đủ bài), Course (quy tắc publish), Auth | `./gradlew test`; báo cáo JaCoCo |
| 6.2 | Source set `integrationTest` dùng Testcontainers (PostgreSQL và RabbitMQ) cho luồng enroll → outbox → consumer | `./gradlew integrationTest` chạy được local và trên CI |
| 6.3 | Postman collection (hoặc chỉ dùng script Python, tùy bạn), có thể chạy bằng newman | Chạy collection trên stack local |

### Giai đoạn 7: CI (10đ, P0)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 7.1 | Checkstyle (hoặc Spotless) và JaCoCo trong `build.gradle.kts`, `./gradlew check` chạy trong CI | `./gradlew check` xanh local; thử vi phạm thì đỏ |
| 7.2 | `ci.yml`: job `build` (wrapper, unit, integration, upload report); job `image` matrix 6 service build và quét Trivy (`CRITICAL` thì fail, upload báo cáo); job `e2e` chạy Compose và script, upload log | Chạy `act` hoặc kiểm tra cú pháp bằng `actionlint`; chạy thật khi bạn push |
| 7.3 | `.github/pull_request_template.md`, cập nhật `CONTRIBUTING.md` (Conventional Commits, branch protection) | Đọc lại |

### Giai đoạn 8: CD (15đ, P0)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 8.1 | `cd.yml`: chạy khi CI trên `main` thành công (`workflow_run`); build và push GHCR `ghcr.io/<owner>/online-learning-<svc>:<sha>`, không dùng riêng `latest` | Chạy thật sau khi push |
| 8.2 | Deploy qua SSH (key và `known_hosts` lấy từ GitHub Secrets), đồng bộ `compose.yml`, `infra/`, `scripts/` lên server, gọi `deploy.sh <sha>` | Log workflow |
| 8.3 | Viết lại `deploy.sh`: lưu tag đang chạy vào `.deploy/current` và `.deploy/previous`, `pull`, `up -d --wait`, `smoke-test.sh` (đăng nhập, xem khóa, ghi danh); lỗi thì tự gọi `rollback.sh` và thoát với mã 1 | Thử local bằng registry tạm: deploy tag tốt, rồi tag lỗi → tự rollback |
| 8.4 | Bản lỗi có kiểm soát: biến `DEMO_FAULT=readiness` làm readiness DOWN (chỉ bật được qua env, mặc định tắt) | Deploy với cờ bật → rollback; log làm minh chứng |
| 8.5 | `docs/deployment.md`: chuẩn bị VPS (Docker, swap 4 GB, firewall), `.env` trên server, đăng nhập GHCR, danh sách secrets | Bạn làm theo trên VPS |

### Giai đoạn 9: Monitoring (10đ, P1)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 9.1 | Tag `application` cho metrics; dashboard tổng quan và dashboard theo service (biến `$application`): CPU, memory, heap, GC, thread, request rate, p95/p99, error rate %, health; metrics nghiệp vụ (số ghi danh, bài nộp, outbox chưa gửi) | Mở Grafana, chạy script tạo tải, thấy số liệu thay đổi |
| 9.2 | Scrape RabbitMQ (plugin prometheus cổng 15692), postgres-exporter, node-exporter | Target `up` trong Prometheus |
| 9.3 | Alert: `ServiceDown`, `HighErrorRate` (5xx > 5% trong 5 phút), `DlqNotEmpty` | `promtool check rules`; `chaos.sh` làm alert firing |
| 9.4 | `scripts/load.py` (hoặc k6) tạo tải thật | Panel request rate và latency thay đổi |

### Giai đoạn 10: Logging (10đ, P1)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 10.1 | Log JSON (`logging.structured.format.file: ecs` của Spring Boot 3.4), Fluent Bit parser JSON, index theo ngày, ILM giữ 7 ngày | Query ES theo `correlationId` |
| 10.2 | Nginx sinh `X-Correlation-ID` nếu thiếu (`$request_id`), ghi access log JSON để Fluent Bit thu | Một request ra log ở gateway, enrollment, course, notification cùng một ID |
| 10.3 | Đặt MDC ở mọi consumer và ở `OutboxRelay`; không log header `Authorization`, mật khẩu, nội dung bài làm | `grep` log không thấy token; test kiểm tra MDC |
| 10.4 | Script import data view và saved search vào Kibana | Mở Kibana thấy sẵn data view `learning-*` |

### Giai đoạn 11: Tài liệu và minh chứng (5đ + 10đ)

| Bước | Việc làm | Kiểm chứng |
|---|---|---|
| 11.1 | README: cài đặt, chạy local, triển khai, vận hành, xử lý lỗi, secrets, lý do chọn monorepo | Người khác làm theo được từ đầu |
| 11.2 | `docs/architecture.md` (sơ đồ triển khai, ranh giới dữ liệu, quyết định kỹ thuật), `business-flows.md`, `api.md` (v1, mã lỗi, quyền), `events.md`, `runbook.md` | Đọc lại, đối chiếu với code |
| 11.3 | `docs/demo.md` cho 6 kịch bản ĐC 8; `docs/evidence/` kèm danh sách ảnh cần chụp | Diễn tập demo theo tài liệu |

### Thứ tự đề xuất và việc cần bạn chuẩn bị

Thứ tự: 0 → 1 → 3.1 → 2 cùng 3.2–3.4 → 5.1 → 4 → 6 → 7 → 8 → 9 → 10 → 11. Giai đoạn 1 và 3.1 nhỏ, ít rủi ro, nên làm trước. Giai đoạn 2 thay đổi chữ ký API nên làm cùng việc đổi route.

Cần bạn quyết định hoặc chuẩn bị:

1. Duyệt các lựa chọn: giữ Nginx, giữ Spring Boot 3.4.x (nâng lên bản vá 3.5.x nếu Trivy báo `CRITICAL`), giữ JdbcTemplate và `spring.sql.init` (Flyway để P2), JWT RS256 qua JWKS.
2. Postman collection hay chỉ dùng script Python.
3. Trước Giai đoạn 8: repo GitHub, VPS (IP, user SSH), quyền GHCR. Tôi sẽ liệt kê tên secrets cần tạo, bạn tự nhập giá trị.
4. Kịch bản demo 1 cần một nhánh và PR tạm. Việc này bạn tự làm lúc demo, hoặc cho phép tôi tạo riêng lúc đó.
