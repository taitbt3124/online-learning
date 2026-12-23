# Kiến trúc

```mermaid
flowchart TD
  W[Web] --> G[Nginx Gateway]
  G --> U[User]
  G --> C[Course]
  G --> E[Enrollment]
  G --> P[Progress]
  G --> A[Assessment]
  G --> N[Notification]
  E --> C
  P --> E
  P --> C
  A --> E
  E --> R[RabbitMQ]
  A --> R
  R --> N
  U --> D[(PostgreSQL databases)]
  C --> D
  E --> D
  P --> D
  A --> D
  N --> D
  M[Prometheus] --> U
  M --> C
  M --> E
  M --> P
  M --> A
  M --> N
  F[Fluent Bit] --> ES[Elasticsearch]
  ES --> K[Kibana]
```

Mỗi mũi tên đến PostgreSQL dùng database riêng. Prometheus đọc metrics của từng dịch vụ. Fluent Bit đọc file log từ volume chung khi bật profile logs.

## Ghi danh và học

```mermaid
sequenceDiagram
  participant W as Web
  participant E as Enrollment
  participant C as Course
  participant R as RabbitMQ
  participant N as Notification
  participant P as Progress
  participant A as Assessment
  W->>E: Ghi danh
  E->>C: Kiểm tra khóa học
  E->>R: Sự kiện ghi danh
  R->>N: Lưu thông báo
  W->>P: Hoàn thành bài học
  P->>E: Kiểm tra ghi danh
  P->>C: Kiểm tra bài học
  W->>A: Nộp câu trả lời
  A->>E: Kiểm tra ghi danh
  A->>R: Sự kiện kết quả
  R->>N: Lưu thông báo
```

Khóa chính của tiến độ ngăn ghi trùng. Mã requestId duy nhất giúp trả lại kết quả đã lưu khi gửi lại cùng yêu cầu.
