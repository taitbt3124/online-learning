# Bàn giao công việc

Cập nhật: 26/12/2026. Làm trực tiếp trên `main`, commit từng bước nhỏ, **chưa push**.

## 1. Mục tiêu

Hoàn thiện dự án DevOps "Nền tảng học trực tuyến" theo:

1. `04_Online_Learning.docx`: đề cương và tiêu chí chấm 100 điểm (ưu tiên cao nhất).
2. `cau-truc-microservice-online-learning (1).md`: thiết kế chi tiết.

Nguyên tắc: tận dụng code đang chạy, giữ cấu trúc `libs/`, `services/`, `infra/`, `scripts/`, `docs/`.

Các lựa chọn đã chốt với người dùng:

- **Công nghệ**: giữ Nginx làm gateway, Spring Boot 3.4.x, JdbcTemplate và `spring.sql.init`. Xác thực bằng JWT RS256 qua JWKS.
- **Kiểm thử API**: chỉ dùng script Python, không làm Postman.
- **CD**: người dùng đã có repo GitHub và VPS nhưng chưa cung cấp thông tin. Cần tên repo, host, user và cổng SSH. Người dùng tự nhập giá trị secrets.
- **Demo PR**: được tạo nhánh demo tạm và mở PR bằng `gh`, nhưng phải hỏi lại trước khi push.

Tài liệu tham chiếu:

- `docs/gap-analysis.md`: bảng khoảng cách, đối chiếu API, mã lỗi, phân quyền, event, outbox/DLQ, idempotency, 10 hạng mục chấm và kế hoạch chi tiết.
- `/home/trantai/.claude/plans/l-p-l-i-c-c-i-u-bright-thacker.md`: kế hoạch đã duyệt.

## 2. Đã làm (đã commit)

| Commit | Nội dung | Đã kiểm chứng |
|---|---|---|
| `618131b` | Mốc: tách module Gradle theo service, kèm `docs/gap-analysis.md` | build, Compose, 3 script đạt |
| `590a08f` | Xóa report test cũ trong `reports/` | build |
| `8c3e2a0` | Dockerfile non-root (uid 10001), build riêng từng service, tách layer Spring Boot. Sửa ca TC06 bị race trong `business_cases.py` | `id` trong container = 10001, 3 script đạt |
| `6ad166b` | Compose: network `edge`/`backend`/`observability`, `mem_limit`/`cpus`, healthcheck và restart cho mọi container, gateway chờ service healthy, bỏ mật khẩu mặc định (`${VAR:?}`), port quản trị chỉ bind `127.0.0.1`. Thêm `.env.example`; CI tạo `.env` từ file mẫu | 11 container healthy, 3 script đạt |
| `c48b3af` | `infra/postgres/init-databases.sh`: mỗi service một role DB riêng, `REVOKE CONNECT FROM PUBLIC`. Script idempotent, chuyển được volume cũ | `course_svc` không vào được `userdb`; container postgres mới khởi tạo đúng 6 database và 6 owner |
| `6d0b08e` | Mọi cổng publish trong Compose chỉ bind `127.0.0.1` (thêm gateway, Grafana, Kibana) | `docker compose ps`, 3 script đạt |
| `6024a0d` | `common-web`: `Errors` (401/403/404/409/422/415/503); advice map 409/413/400 và gắn `correlationId` vào lỗi; RestClient timeout 2s/3s, retry 3 lần cho GET khi lỗi I/O hoặc 5xx, chuyển tiếp token và Correlation ID; graceful shutdown. 6 test mới | Dừng `course` → thử 3 lần rồi trả 503; test xanh |

## 3. Giai đoạn 5, event và projection (đã commit)

Commit "feat(messaging): JSON event contract, reliable outbox and projections". Đã kiểm chứng lại trên stack mới (volume trống) ngày 26/12/2026. Việc tiếp theo là mục 4.1.

Thay đổi:

- **`libs/common-messaging`** (thay `EventPublisher` cũ):
  - `EventEnvelope`: định dạng JSON `{eventId,type,occurredAt,correlationId,payload}`.
  - `EventTypes`: các routing key theo thiết kế mục 5.
  - `OutboxWriter.append(type,payload)`: ghi event trong cùng transaction nghiệp vụ.
  - `OutboxRelay`: dùng publisher confirm dạng correlated cùng `mandatory`. Message bị trả về thì không đánh dấu đã gửi. Thử lại với backoff tăng dần, tối đa 5 phút. Có metrics `outbox_pending_events`, `outbox_published_events`, `outbox_failed_attempts`.
  - `ProcessedEventStore`: bảng `processed_events`.
  - `EventConsumer`: một listener cho mỗi service, đặt MDC correlation, bỏ qua event trùng, có metrics `events_consumed`.
  - `EventHandler`, `EnrollmentProjection`: bỏ qua event có `version` cũ hơn.
  - `MessagingInfrastructure`: mỗi service khai báo queue riêng kèm `<queue>.dlq` theo `app.messaging.queue` và `app.messaging.bindings`.
  - `schema-messaging.sql`.
- **Course**:
  - Publish ghi `course.published` kèm `lessonIds`.
  - `PublishedCourseBackfill` phát event cho các khóa đã publish trước đây (cột `announced`).
  - Projection `active_enrollments`.
- **Enrollment**:
  - Thêm cột `id` và `version`. Phát `enrollment.created` và `enrollment.cancelled`.
  - Nhận `course.completed` và `course.published`.
  - `EnrollmentBackfill` cho các bản ghi cũ.
  - Xóa `CompletionListener`.
- **Progress**: bỏ gọi REST, dùng projection `course_lessons` và `active_enrollments`. Phát `course.completed`.
- **Assessment**:
  - Xóa mô hình cũ `Assessment.java` (giữ bảng trong DB). Tách `Grading.java`.
  - Dùng projection `published_courses` và `active_enrollments`.
  - Phát `assessment.graded` và `assessment.submitted`.
  - Seed quiz mẫu `…0005`.
- **Notification**: nhận 6 loại event và tạo thông báo cho học viên hoặc giảng viên. Bảng `courses` lưu tên khóa.
- **User Service**: bỏ phụ thuộc `common-messaging`.
- **application.yml** của 6 service được sinh lại từ một mẫu chung: tag metrics `application`, chỉ mở `health,info,prometheus`, cấu hình confirm, returns và mandatory.
- **Script**:
  - `smoke.py` và `business_cases.py` chuyển sang API quiz, có chờ projection.
  - `extended_flow.py` có retry.
  - Thêm `scripts/dlq_demo.sh`.

Kết quả đã chạy:

- `./gradlew build` xanh.
- `docker compose up -d --build --wait` healthy.
- `smoke.py`, `business_cases.py` và `extended_flow.py` đều đạt.
- `dlq_demo.sh`: message hỏng vào `notification.events.dlq` sau 3 lần thử.
- Dừng `enrollment`: Progress vẫn ghi nhận bài học (`200`).
- Lúc khởi động, 9 event bị trả về vì queue chưa có. Outbox tự gửi lại thành công, hiện 0 dòng chờ.

Lưu ý:

- Nếu `./gradlew build` báo `cannot find symbol Grading` thì đó là cache biên dịch cũ. Chạy `./gradlew :services:assessment-service:clean` rồi build lại.
- Queue cũ `learning.notifications` (65 message), `learning.notifications.v2` và `learning.enrollment.completions.v2` không còn consumer. Chưa xóa. Cần ghi vào runbook cách xóa bằng `rabbitmqctl delete_queue`.
- Lúc trước có xóa image local `online-learning-build`. Đó là image build stage cũ; các image `online-learning:demo-v1/v2/local` không bị đụng tới.

## 4. Việc còn lại (theo `docs/gap-analysis.md` mục 4)

Thứ tự đã điều chỉnh: event làm trước xác thực, vì kiểm tra quyền cần dữ liệu projection.

1. **Xác thực, phân quyền và API `/api/v1`** (P0):
   - User Service: register, login, refresh, logout, JWKS, seed ADMIN từ env, đổi `TEACHER` → `INSTRUCTOR`. Seed tài khoản demo chỉ khi có biến `DEMO_USERS_PASSWORD`.
   - `common-web`: `SecurityConfig` dùng chung và `CurrentUser`. Thêm handler cho `AccessDeniedException` → 403.
   - Các service còn lại: lấy danh tính từ JWT, kiểm tra role và chủ khóa theo thiết kế mục 13.
   - Sửa mã lỗi theo bảng 2.2 của gap analysis. Hiện vẫn dùng `ApiSupport.require` → 400.
   - Publish kiểm tra mỗi bài có tài liệu; seed bài mẫu kèm một file PDF.
   - Enrollment gọi `GET /courses/{id}/summary` để trả 404 hoặc 409.
   - Cập nhật Nginx routes, `web/app.js` (đăng nhập, menu theo role) và các script.
   - Test `@WebMvcTest` cho từng ô "Không" trong bảng quyền; script `authz_cases.py`.
2. **Test**: unit test JUnit 5 + Mockito; source set `integrationTest` dùng Testcontainers (PostgreSQL, RabbitMQ); JaCoCo; Checkstyle.
3. **CI**: job build (unit + integration + quality); job image (matrix + Trivy, fail khi `CRITICAL`); job e2e; upload artifact. Thêm PR template, cập nhật CONTRIBUTING.
4. **CD**:
   - `cd.yml`: push GHCR với tag SHA, deploy qua SSH.
   - Viết lại `deploy.sh` và `rollback.sh`: lưu tag hiện tại và tag trước, chạy smoke, lỗi thì tự rollback.
   - Bản lỗi có kiểm soát bằng cờ `DEMO_FAULT`.
   - Hướng dẫn chuẩn bị VPS.
   - Cần thông tin repo và VPS từ người dùng.
5. **Monitoring**: dashboard tổng quan và dashboard theo service (biến `$application`); scrape RabbitMQ (cổng 15692), postgres-exporter, node-exporter; alert `HighErrorRate` và `DlqNotEmpty`; `scripts/load.py`, `scripts/chaos.sh`.
6. **Logging**: log JSON ECS, sửa parser Fluent Bit; Nginx sinh `X-Correlation-ID` và ghi access log JSON; script import data view vào Kibana; chạy lại profile `logs` để kiểm chứng.
7. **Tài liệu**: README, `architecture.md` (thêm sơ đồ triển khai), `business-flows.md`, cập nhật `api.md` và `events.md` (hiện mô tả định dạng event cũ), `runbook.md`, `demo.md`, `docs/evidence/`.
8. **Demo PR**: tạo nhánh tạm với commit làm hỏng test để CI chặn. Hỏi trước khi push.

## 5. Lệnh build và test

```bash
# Chuẩn bị (một lần): .env không được commit
cp .env.example .env            # thay mọi giá trị change-me
# Volume tạo từ thời container còn chạy bằng root cần đổi chủ sở hữu:
docker run --rm -v online-learning_applogs:/l -v online-learning_materials:/m busybox chown -R 10001 /l /m
# Volume postgres cũ: tạo role cho từng service
docker compose up -d postgres --wait
docker compose exec postgres bash /docker-entrypoint-initdb.d/01-databases.sh

# Build và unit test
./gradlew build
./gradlew :libs:common-web:test          # test retry và mã lỗi

# Chạy stack và kiểm thử nghiệp vụ
docker compose up -d --build --wait
python3 scripts/smoke.py
python3 scripts/business_cases.py
python3 scripts/extended_flow.py
bash scripts/dlq_demo.sh                 # minh chứng retry và DLQ

# Log tập trung (tốn thêm khoảng 2 GB RAM)
docker compose --profile logs up -d --wait

# Kiểm tra nhanh
docker compose ps
docker compose exec rabbit rabbitmqctl list_queues name messages consumers
```

Mọi cổng publish trong `compose.yml` chỉ bind `127.0.0.1` (yêu cầu của người dùng), nên không truy cập được từ máy khác. Trên VPS cần reverse proxy chạy trên host hoặc SSH tunnel, ví dụ `ssh -L 8088:127.0.0.1:8088 user@host`.

Giao diện: web http://localhost:8088, Grafana http://localhost:3000 (mật khẩu trong `.env`), Prometheus http://127.0.0.1:9090, RabbitMQ http://127.0.0.1:15672, Kibana http://localhost:5601.
