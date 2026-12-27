# Event

Exchange `learning.events` (topic). Mỗi message là JSON:

```json
{
  "eventId": "0b0c...", "type": "enrollment.created", "occurredAt": "2026-12-26T10:00:00Z",
  "correlationId": "6f1c...",
  "payload": { "enrollmentId": "...", "studentId": "...", "courseId": "...", "version": 1, "status": "ACTIVE" }
}
```

| Event | Bên phát | Payload | Bên nhận |
|---|---|---|---|
| `course.published` | Course | `courseId, instructorId, title, lessonIds` | Enrollment, Progress, Assessment, Notification |
| `enrollment.created` | Enrollment | `enrollmentId, studentId, courseId, version, status` | Course, Progress, Assessment, Notification |
| `enrollment.cancelled` | Enrollment | như trên, thêm `reason: FAILED` khi hệ thống tự hủy | Course, Progress, Assessment, Notification |
| `enrollment.failed` | Course, Progress hoặc Assessment | `studentId, courseId, version` | Enrollment |
| `course.completed` | Progress | `studentId, courseId` | Enrollment, Notification |
| `assessment.submitted` | Assessment | `submissionId, quizId, courseId, studentId, instructorId` | Notification |
| `assessment.graded` | Assessment | `submissionId, quizId, courseId, studentId, score` | Notification |

Mỗi service nhận có một queue `<service>.events` và một queue lỗi `<service>.events.dlq`. Mọi service đều khai báo đủ các queue này khi kết nối (`MessagingInfrastructure`), nên service khởi động sau vẫn nhận được event đã gửi trước đó.

## Gửi

1. Nghiệp vụ ghi dữ liệu và một dòng `outbox` trong cùng transaction.
2. `OutboxRelay` đọc dòng chờ (`FOR UPDATE SKIP LOCKED`), gửi, đợi broker xác nhận rồi mới đánh dấu đã gửi.
3. Broker từ chối, hoặc không queue nào nhận, thì thử lại với khoảng cách tăng dần, tối đa 5 phút.

## Nhận

1. Ghi `eventId` vào `processed_events`. Đã có thì bỏ qua.
2. Xử lý trong cùng transaction.
3. Lỗi thì thử 3 lần (cách 1 giây rồi 2 giây), sau đó chuyển vào `.dlq`.

## Bù trừ

Course, Progress hoặc Assessment không xử lý được `enrollment.created` sau 3 lần thì `CompensatingRecoverer` gửi `enrollment.failed`, rồi mới chuyển message vào `.dlq`. Enrollment hủy đúng phiên bản ghi danh đó và phát `enrollment.cancelled`, các service còn lại thu hồi quyền học.

- `enrollment.failed` gửi thẳng lên RabbitMQ, không qua outbox, vì database của service có thể đang lỗi.
- `eventId` suy ra từ event gốc: hai service cùng lỗi, hoặc gửi lại message từ DLQ, chỉ hủy một lần.
- Ghi danh đã hủy, đã ghi danh lại hoặc đã hoàn thành thì không bị ảnh hưởng.

Đổi hợp đồng: chỉ thêm trường mới, không đổi nghĩa trường cũ. Cần thay đổi không tương thích thì tạo loại event mới.
