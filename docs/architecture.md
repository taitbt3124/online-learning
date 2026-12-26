# Kiến trúc hệ thống

```mermaid
flowchart TD
  W[Web / API client] --> G[Nginx gateway]
  G --> U[User]
  G --> C[Course]
  G --> E[Enrollment]
  G --> P[Progress]
  G --> A[Assessment]
  G --> N[Notification]
  E --> C
  P --> C
  P --> E
  A --> E
  E --> Q[RabbitMQ]
  P --> Q
  A --> Q
  Q --> N
  Q --> E
  U --> D[(PostgreSQL)]
  C --> D
  E --> D
  P --> D
  A --> D
  N --> D
```

Mỗi service có ứng dụng Spring Boot, image và database riêng. PostgreSQL dùng chung một instance trong môi trường Compose. Các service truy cập dữ liệu của nhau qua REST hoặc nhận sự kiện qua RabbitMQ. Thông tin chi tiết về sự kiện nằm trong [events.md](events.md).

## Luồng nghiệp vụ

```mermaid
sequenceDiagram
  participant C as Client
  participant S as Course
  participant E as Enrollment
  participant P as Progress
  participant A as Assessment
  participant Q as RabbitMQ
  participant N as Notification
  C->>S: Tạo khóa, chương và bài
  C->>S: Xuất bản
  C->>E: Ghi danh
  E->>S: Kiểm tra khóa đã xuất bản
  E->>Q: enrolled qua outbox
  Q->>N: Lưu thông báo
  C->>P: Hoàn thành bài
  P->>E: Kiểm tra ghi danh
  P->>S: Lấy danh sách bài
  P->>Q: completed khi đủ bài
  Q->>E: Cập nhật trạng thái
  Q->>N: Lưu thông báo
  C->>A: Nộp quiz
  A->>E: Kiểm tra ghi danh
  A->>Q: result qua outbox
  Q->>N: Lưu kết quả
```

Gateway định tuyến theo đường dẫn. Prometheus thu thập metrics từ Actuator của từng ứng dụng. Grafana đọc dữ liệu từ Prometheus. Profile logs bật Fluent Bit, Elasticsearch và Kibana để tập trung log.
