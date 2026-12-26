# Kiến trúc

## Thành phần

```mermaid
flowchart LR
  W[Trình duyệt] --> G[Nginx gateway]
  G --> U[User] & C[Course] & E[Enrollment] & P[Progress] & A[Assessment] & N[Notification]
  E -- REST: trạng thái khóa --> C
  U & C & E & P & A & N --> D[(PostgreSQL: 6 database)]
  C & E & P & A -- outbox --> Q{{RabbitMQ learning.events}}
  Q --> C & E & P & A & N
  C --> F[(Volume tài liệu)]
```

Các service còn tải khóa công khai (JWKS) từ User Service để tự kiểm tra token.

| Service | Trách nhiệm | Dữ liệu sở hữu | Bản sao từ event |
|---|---|---|---|
| User | Tài khoản, đăng nhập, vai trò | `users`, `refresh_tokens` | |
| Course | Khóa, chương, bài, tài liệu | `courses`, `chapters`, `lessons`, `lesson_materials` | Học viên đang học |
| Enrollment | Ghi danh và trạng thái | `enrollments` | Chủ khóa |
| Progress | Bài đã học, hoàn thành khóa | `progress`, `course_completions` | Danh sách bài, học viên đang học |
| Assessment | Quiz, bài nộp, điểm | `quizzes`, `quiz_questions`, `quiz_submissions`, `quiz_essay_grades` | Chủ khóa, học viên đang học |
| Notification | Thông báo trong ứng dụng | `notifications` | Tên khóa |

**Ranh giới dữ liệu.** Mỗi service có database và tài khoản PostgreSQL riêng, không kết nối được vào database khác. Cần dữ liệu của nhau thì dùng bản sao dựng từ event. Chỉ có một lời gọi REST giữa các service: Enrollment hỏi Course trước khi ghi danh, vì cần câu trả lời ngay lúc đó.

## Triển khai

```mermaid
flowchart LR
  Dev[Pull Request] --> CI[GitHub Actions CI: build, test, Trivy, e2e]
  CI -- merge vào main --> CD[GitHub Actions CD]
  CD -- push image theo SHA --> R[GHCR]
  CD -- SSH --> S
  R --> S
  subgraph S[Linux server, Docker Compose]
    direction TB
    GW[Gateway] --> APP[6 service] --> DB[(PostgreSQL, RabbitMQ)]
    PR[Prometheus] --> GR[Grafana]
    FB[Fluent Bit] --> ES[Elasticsearch] --> KB[Kibana]
  end
```

| Network | Thành phần |
|---|---|
| `edge` | Gateway, Grafana, Kibana |
| `backend` | Service, PostgreSQL, RabbitMQ, gateway, Prometheus |
| `observability` | Prometheus, Grafana, exporter, Fluent Bit, Elasticsearch, Kibana |

Service, PostgreSQL và Elasticsearch không publish cổng ra máy chủ.

## Bảo mật

- Access token RS256 sống 15 phút. Danh tính và vai trò chỉ lấy từ token đã kiểm tra chữ ký.
- `@PreAuthorize` kiểm tra vai trò, tầng service kiểm tra chủ khóa. Đường dẫn không được liệt kê thì mặc định cần đăng nhập.
- Refresh token dùng một lần, chỉ lưu bản băm. Mật khẩu băm bằng BCrypt.
- Container ứng dụng chạy bằng user 10001. Bí mật lấy từ `.env`, thiếu là Compose dừng ngay.
- Log không ghi header `Authorization`, nội dung request hay query string.

## Độ tin cậy

| Rủi ro | Cách xử lý |
|---|---|
| Ghi dữ liệu xong nhưng mất event | Outbox ghi cùng transaction, chỉ đánh dấu đã gửi khi broker xác nhận |
| Event đến hai lần | Bảng `processed_events` trong cùng transaction với thay đổi |
| Event đến sai thứ tự | Mỗi thay đổi ghi danh có `version`, bản cũ bị bỏ qua |
| Message hỏng | Thử 3 lần rồi vào hàng đợi `.dlq`, có cảnh báo |
| Người dùng bấm hai lần | Khóa chính, `ON CONFLICT` và `Idempotency-Key` |
| Course Service chậm hoặc dừng | Timeout 2s kết nối, 3s đọc, thử tối đa 3 lần, rồi trả 503 |
| User Service dừng | Khóa công khai đã cache, các service khác vẫn chạy |
