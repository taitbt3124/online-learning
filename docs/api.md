# API

Gateway mặc định ở http://localhost:8088. Các request POST nhận JSON. ID có định dạng UUID.

| Phương thức | Đường dẫn | Nội dung |
|---|---|---|
| GET | /api/user | Danh sách tài khoản |
| POST | /api/user | name, role gồm STUDENT, TEACHER hoặc ADMIN |
| GET | /api/user/{id} | Tài khoản |
| GET | /api/course | Danh sách khóa học |
| POST | /api/course | title, instructor |
| GET | /api/course/{id} | Khóa học |
| GET | /api/course/{id}/lessons | Danh sách bài học |
| POST | /api/course/{id}/lessons | title, content |
| POST | /api/enrollment | userId, courseId |
| GET | /api/enrollment/{user}/{course} | Trạng thái ghi danh |
| DELETE | /api/enrollment/{user}/{course} | Hủy ghi danh |
| POST | /api/progress | userId, courseId, lessonId |
| GET | /api/progress/{user} | Tiến độ |
| POST | /api/assessment | courseId, question, options, correctIndex |
| GET | /api/assessment/course/{course} | Câu hỏi của khóa học |
| POST | /api/assessment/{id}/submit | userId, answer, requestId |
| GET | /api/notification/{user} | Thông báo |

Chỉ số đáp án bắt đầu từ 0. Điểm một câu là 100 khi đúng và 0 khi sai. Gửi lại cùng requestId sẽ trả kết quả trước đó.
