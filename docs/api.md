# API

Địa chỉ gốc: `http://127.0.0.1:8088/api/v1`. Gửi `Authorization: Bearer <accessToken>` trừ khi ghi là công khai. Danh tính luôn lấy từ token.

Vai trò: **S** học viên, **I** giảng viên, **A** quản trị. "Chủ khóa" là giảng viên tạo khóa đó.

## Tài khoản

| API | Quyền | Ghi chú |
|---|---|---|
| `POST /auth/register` | Công khai | `{email, password, fullName}`. Luôn tạo học viên. 409 nếu trùng email |
| `POST /auth/login` | Công khai | Trả `accessToken`, `refreshToken`, `expiresIn`, `user` |
| `POST /auth/refresh` | Công khai | `{refreshToken}`. Token cũ hết hiệu lực |
| `POST /auth/logout` | Công khai | `{refreshToken}`, 204 |
| `GET`, `PATCH /users/me` | Đăng nhập | Sửa `{fullName}` |
| `PUT /users/me/password` | Đăng nhập | `{oldPassword, newPassword}`, thu hồi mọi phiên |
| `POST /users/lookup` | I, A | `{ids}`, chỉ trả họ tên |
| `GET /users`, `GET /users/stats` | A | |
| `PATCH /users/{id}/role`, `/status` | A | `{role}`, `{enabled}`. Không áp dụng cho chính mình |

## Khóa học

| API | Quyền | Ghi chú |
|---|---|---|
| `GET /courses` | Đăng nhập | Khóa đã xuất bản |
| `GET /courses/{id}` | Đăng nhập | Mục lục. Bản nháp chỉ chủ khóa và A xem được |
| `GET /courses/{id}/summary` | Đăng nhập | Trạng thái khóa, Enrollment dùng |
| `GET /courses/mine` / `/all` / `/stats` | I / A / I, A | |
| `POST /courses` | I | `{title, description}` |
| `PUT`, `DELETE /courses/{id}` | Chủ khóa | Chỉ xóa được bản nháp |
| `POST /courses/{id}/chapters` | Chủ khóa | `{title, position}` |
| `POST /chapters/{id}/lessons` | Chủ khóa | multipart: `title, content, position, files` |
| `POST /courses/{id}/publish` | Chủ khóa | |
| `GET /lessons/{id}` | Đã ghi danh, chủ khóa, A | Nội dung và tài liệu |
| `PUT`, `DELETE /lessons/{id}` | Chủ khóa | |
| `POST /lessons/{id}/materials`, `DELETE /materials/{id}` | Chủ khóa | Bài luôn còn ít nhất một tài liệu |
| `GET /materials/{id}/url` | Như xem bài | Trả liên kết có chữ ký, hạn 10 phút |
| `GET /files/{id}?exp&sig` | Người có liên kết | Hỗ trợ `Range` |

Tài liệu: PDF, PPT, PPTX, MP4, WebM, tối đa 100 MB mỗi tệp.

## Học tập

| API | Quyền | Ghi chú |
|---|---|---|
| `POST /enrollments` | S | `{courseId}`. 201 khi mới, 200 khi đang học |
| `GET /enrollments/me`, `DELETE /enrollments/{id}` | S | Chỉ ghi danh của mình |
| `GET /enrollments/courses/{id}`, `.../stats` | Chủ khóa, A | |
| `PUT /progress/lessons/{id}/complete` | S | Gọi lặp an toàn |
| `GET /progress/courses/{id}` | S | |
| `GET /progress/courses/{id}/report` | Chủ khóa, A | |
| `GET /notifications/me`, `PATCH /notifications/{id}/read` | Đăng nhập | |

## Bài kiểm tra

| API | Quyền | Ghi chú |
|---|---|---|
| `POST /quizzes` | Chủ khóa | `questions: [{question, type: MCQ hoặc ESSAY, options, correctIndex}]`, trắc nghiệm có 2 đến 10 lựa chọn, một đáp án đúng |
| `GET /quizzes?courseId=`, `GET /quizzes/{id}` | Đã ghi danh, chủ khóa, A | Không kèm đáp án đúng |
| `POST /quizzes/{id}/submissions` | S | Header `Idempotency-Key` (UUID), `{answers: [0, null], essays: {questionId: "..."}}` |
| `GET /submissions/me` | S | |
| `GET /submissions/{id}` | Người nộp, chủ khóa, A | |
| `GET /quizzes/{id}/submissions?status=`, `.../stats` | Chủ khóa, A | |
| `PUT /submissions/{id}/grade` | Chủ khóa, A | `{grades: [{questionId, score, feedback}]}`, đủ mọi câu tự luận |

## Phân trang

Danh sách trả `{items, page, size, total}`. Tham số `page` từ 0, `size` từ 1 đến 100. Các API `mine` và `me` (trừ thông báo) trả mảng đầy đủ.

## Lỗi

Theo RFC 7807, `Content-Type: application/problem+json`:

```json
{"type": "about:blank", "title": "Conflict", "status": 409, "detail": "Khóa học chưa xuất bản", "correlationId": "6f1c..."}
```

| Mã | Ý nghĩa |
|---|---|
| 400 | Dữ liệu thiếu hoặc sai |
| 401 | Chưa đăng nhập, token sai hoặc hết hạn |
| 403 | Sai vai trò, không phải chủ khóa, chưa ghi danh |
| 404 | Không tồn tại |
| 409 | Trùng hoặc sai trạng thái |
| 413 / 415 | Tệp quá lớn / sai định dạng |
| 422 | Vi phạm quy tắc nghiệp vụ |
| 429 | Gọi `/auth/` quá nhanh |
| 503 | Service phụ thuộc không phản hồi |

Mọi response có header `X-Correlation-ID`. Gửi kèm một UUID ở header này thì hệ thống dùng lại nó.
