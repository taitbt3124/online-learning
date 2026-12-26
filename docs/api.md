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

## API bổ sung

| Phương thức | Đường dẫn | Nội dung |
|---|---|---|
| GET, POST | /api/course/{id}/chapters | Danh sách hoặc tạo chương với title, position |
| POST | /api/course/{id}/publish | Xuất bản khóa có bài học |
| GET | /api/enrollment/student/{id} | Danh sách và trạng thái ghi danh |
| GET | /api/progress/{user}/courses/{course} | Số bài hoàn thành, tổng số và phần trăm |
| POST | /api/assessment/quizzes | Tạo quiz với courseId, title, questions |
| GET | /api/assessment/quizzes/{id} | Xem quiz |
| POST | /api/assessment/quizzes/{id}/submissions | studentId, answers và header Idempotency-Key dạng UUID |
| GET | /api/assessment/submissions/student/{id} | Kết quả quiz |
| PATCH | /api/notification/{id}/read?user={id} | Đánh dấu đã đọc |

Mỗi phần tử questions gồm question, options và correctIndex. Bài học có thể nhận thêm chapterId và position. Khóa học mới ở trạng thái DRAFT và cần xuất bản trước khi ghi danh.

Danh sách quiz theo khóa dùng `GET /api/assessment/quizzes?courseId={id}`.

## Tài liệu, tự luận và thống kê

- Tạo bài học bằng `POST /api/course/{id}/lessons` với multipart gồm `title`, `content`, `chapterId` (nếu có), `position` và một hoặc nhiều trường `files`. Các định dạng được nhận gồm PPT, PPTX, PDF, MP4 và WebM.
- `GET /api/course/{id}/lessons/{lesson}/materials` trả về thông tin tài liệu. API hiện chưa cung cấp nội dung tệp để xem hoặc tải xuống. Bài học có sẵn có thể chưa có tài liệu.
- Câu hỏi quiz dùng `type` bằng `MCQ` hoặc `ESSAY`. Câu trắc nghiệm gồm options và correctIndex. Khi nộp bài, gửi answers theo thứ tự câu hỏi và essays là ánh xạ từ mã câu hỏi sang câu trả lời.
- `GET /api/assessment/submissions/pending` liệt kê bài chờ chấm. `GET /api/assessment/submissions/{id}/essays` xem câu tự luận. `PATCH /api/assessment/submissions/{id}/essays/{question}` nhận score từ 0 đến 100 và feedback.
- Điểm cuối là trung bình các câu, làm tròn đến số nguyên. Bài có tự luận chờ đủ điểm trước khi phát thông báo kết quả.
- `GET /api/enrollment/course/{id}` trả danh sách ghi danh. `GET /api/progress/courses/{id}/stats` trả tiến độ theo học viên. `GET /api/assessment/courses/{id}/results` trả kết quả quiz.
