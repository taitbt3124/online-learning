# Luồng nghiệp vụ

## Từ tạo khóa tới hoàn thành

```mermaid
sequenceDiagram
  actor I as Giảng viên
  actor H as Học viên
  participant C as Course
  participant E as Enrollment
  participant P as Progress
  participant Q as RabbitMQ
  participant N as Notification
  I->>C: Tạo khóa, chương, bài kèm tài liệu
  I->>C: Xuất bản
  C->>Q: course.published
  Q-->>E: Lưu chủ khóa
  Q-->>P: Lưu danh sách bài
  H->>E: Ghi danh
  E->>C: Khóa đã xuất bản chưa?
  E->>Q: enrollment.created
  Q-->>P: Mở quyền học
  Q-->>N: Thông báo ghi danh
  H->>P: Hoàn thành từng bài
  P->>Q: course.completed (khi đủ bài)
  Q-->>E: Chuyển COMPLETED
  Q-->>N: Thông báo hoàn thành
```

Quyền học ở Course, Progress và Assessment mở sau khi event tới, thường dưới một giây.

## Ghi danh thất bại và bù trừ

```mermaid
sequenceDiagram
  actor H as Học viên
  participant E as Enrollment
  participant P as Progress
  participant C as Course, Assessment
  participant N as Notification
  H->>E: Ghi danh
  E-->>H: 201, ACTIVE
  E-)P: enrollment.created
  E-)C: enrollment.created (mở quyền học)
  Note over P: Lỗi cả 3 lần
  P-)E: enrollment.failed
  Note over E: Tự chuyển CANCELLED
  E-)C: enrollment.cancelled (thu hồi quyền học)
  E-)N: enrollment.cancelled, reason FAILED
  N-->>H: Ghi danh không thành công, vui lòng ghi danh lại
```

Course và Assessment lỗi cũng đi theo luồng này. Notification lỗi thì không hủy ghi danh, vì học viên vẫn học được.

## Làm bài và chấm bài

```mermaid
sequenceDiagram
  actor H as Học viên
  actor I as Giảng viên
  participant A as Assessment
  participant N as Notification
  H->>A: Nộp bài kèm Idempotency-Key
  alt Chỉ có trắc nghiệm
    A-->>H: 201, có điểm ngay
    A-)N: assessment.graded
  else Có câu tự luận
    A-->>H: 201, PENDING_GRADING
    A-)N: assessment.submitted (báo giảng viên)
    I->>A: Chấm đủ các câu tự luận
    A-)N: assessment.graded (báo học viên)
  end
```

Điểm câu trắc nghiệm là 0 hoặc 100, câu tự luận từ 0 đến 100. Điểm bài là trung bình các câu, làm tròn.

## Quy tắc

| Tình huống | Kết quả |
|---|---|
| Xuất bản khóa chưa có bài, hoặc có bài thiếu tài liệu | 422 |
| Thêm hoặc xóa bài sau khi xuất bản | 409 |
| Ghi danh khóa nháp / không tồn tại | 409 / 404 |
| Ghi danh lại khi đang học | 200, trả bản ghi cũ, không phát event |
| Hủy ghi danh | Mất quyền học, giữ nguyên tiến độ. Ghi danh lại thì học tiếp |
| Course, Progress hoặc Assessment không mở được quyền học | Tự hủy ghi danh, báo học viên ghi danh lại |
| Hủy khóa đã hoàn thành | 409 |
| Hoàn thành một bài nhiều lần | Ghi một lần, chỉ phát một `course.completed` |
| Nộp lại cùng key, cùng nội dung / khác nội dung | 200 trả kết quả cũ / 409 |
| Course Service dừng khi ghi danh | 503 sau tối đa 3 lần thử |
