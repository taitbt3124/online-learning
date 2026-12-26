# Sự kiện và độ tin cậy

Các thao tác ghi danh, hủy ghi danh, hoàn thành khóa và chấm bài ghi sự kiện vào bảng outbox trong cùng giao dịch PostgreSQL với dữ liệu nghiệp vụ. Relay lấy các dòng chưa gửi bằng `FOR UPDATE SKIP LOCKED`, gửi đến RabbitMQ và đợi publisher confirm trước khi đánh dấu đã gửi. Relay thử lại ở chu kỳ sau nếu giao dịch thất bại.

Exchange `learning.events` dùng các routing key `learning.enrolled`, `learning.cancelled`, `learning.completed` và `learning.result`. Payload phân tách bằng dấu | theo thứ tự event ID, user ID, correlation ID, message, subject ID. Subject ID có thể rỗng.

Notification lưu theo event ID để bỏ qua bản trùng. Enrollment nhận sự kiện hoàn thành để cập nhật trạng thái đang hoạt động. Consumer thử tối đa ba lần rồi chuyển vào hàng đợi DLQ. Một sự kiện có thể được gửi lại nếu tiến trình dừng sau khi broker xác nhận và trước khi cập nhật outbox.

Progress và Assessment hiện kiểm tra ghi danh qua REST. Chưa có bản sao dữ liệu theo event hoặc cơ chế version cho sự kiện sai thứ tự. Khi phục hồi thủ công, cần đối chiếu trạng thái ghi danh hiện tại trước khi phát lại sự kiện cũ.
