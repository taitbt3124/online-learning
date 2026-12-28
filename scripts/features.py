"""Prints every feature of the application with PASS, FAIL or SKIP: python3 scripts/features.py

Works through the running stack like real users do, on accounts and courses it creates itself. Each check
also tries the cases that must be refused. SKIP means that an earlier step this check needs did not work.
Exits non-zero when a check fails.
"""
import re
import sys
import uuid

from checklist import Checklist, Shared
from client import BASE, PASSWORD, PDF, Client, admin, eventually, login, new_user

s = Shared()
LIST = Checklist()
check = LIST.check


def notified(who, kind):
    return eventually(lambda: any(n["type"] == kind for n in who.get("notifications/me")["items"]))


# ---------------------------------------------------------------- accounts
ACCOUNT = "User Service"


@check(ACCOUNT, "Đăng ký tài khoản học viên")
def _():
    s.student = new_user(name="Học viên kiểm tra")
    assert s.student.get("users/me")["role"] == "STUDENT"
    Client().post("auth/register", {"email": s.student.user["email"], "password": PASSWORD, "fullName": "Trùng"}, expect=409)


@check(ACCOUNT, "Đăng nhập")
def _():
    s.root = admin()
    assert s.root.get("users/me")["role"] == "ADMIN"
    Client().post("auth/login", {"email": s.student.user["email"], "password": "sai-mat-khau"}, expect=401)


@check(ACCOUNT, "Gia hạn phiên và đăng xuất")
def _():
    pair = Client().post("auth/login", {"email": s.student.user["email"], "password": PASSWORD})
    fresh = Client().post("auth/refresh", {"refreshToken": pair["refreshToken"]})["refreshToken"]
    Client().post("auth/logout", {"refreshToken": fresh}, expect=204)
    Client().post("auth/refresh", {"refreshToken": fresh}, expect=401)


@check(ACCOUNT, "Sửa họ tên")
def _():
    s.student.patch("users/me", {"fullName": "Tên mới"})
    assert s.student.get("users/me")["fullName"] == "Tên mới"


@check(ACCOUNT, "Đổi mật khẩu")
def _():
    user = new_user()
    user.put("users/me/password", {"oldPassword": PASSWORD, "newPassword": PASSWORD + "-moi"}, expect=204)
    login(user.user["email"], PASSWORD + "-moi")
    Client().post("auth/login", {"email": user.user["email"], "password": PASSWORD}, expect=401)


@check(ACCOUNT, "Quản trị xem danh sách và thống kê người dùng")
def _():
    assert s.root.get("users")["total"] > 0
    s.root.get("users/stats")


@check(ACCOUNT, "Quản trị cấp quyền giảng viên")
def _():
    s.teacher = new_user("INSTRUCTOR", "Giảng viên kiểm tra", by=s.root)
    assert s.teacher.get("users/me")["role"] == "INSTRUCTOR"


@check(ACCOUNT, "Quản trị khóa và mở lại tài khoản")
def _():
    user = new_user()
    credentials = {"email": user.user["email"], "password": PASSWORD}
    s.root.patch(f"users/{user.id}/status", {"enabled": False})
    Client().post("auth/login", credentials, expect=401)
    s.root.patch(f"users/{user.id}/status", {"enabled": True})
    Client().post("auth/login", credentials)


@check(ACCOUNT, "Phân quyền theo vai trò học viên, giảng viên, quản trị")
def _():
    s.student.post("courses", {"title": "X"}, expect=403)
    s.student.get("users", expect=403)
    Client().get("courses", expect=401)


# ---------------------------------------------------------------- courses
COURSE = "Course Service"


@check(COURSE, "Tạo khóa học (bản nháp)")
def _():
    s.course = s.teacher.post("courses", {"title": "Khóa kiểm tra chức năng"}, expect=201)["id"]


@check(COURSE, "Sửa thông tin khóa học")
def _():
    s.teacher.put(f"courses/{s.course}", {"title": "Khóa kiểm tra (đã sửa)", "description": "Mô tả"})
    assert s.teacher.get(f"courses/{s.course}")["course"]["title"] == "Khóa kiểm tra (đã sửa)"


@check(COURSE, "Thêm chương")
def _():
    s.chapter = s.teacher.post(f"courses/{s.course}/chapters", {"title": "Chương 1", "position": 0}, expect=201)["id"]


@check(COURSE, "Thêm bài học kèm tài liệu")
def _():
    s.lessons = [s.teacher.upload(f"chapters/{s.chapter}/lessons", {"title": f"Bài {n}", "content": "Nội dung", "position": n},
                                  expect=201)["id"] for n in range(2)]
    s.teacher.upload(f"chapters/{s.chapter}/lessons", {"title": "X", "content": "X"}, files=(("virus.exe", b"MZ" * 20),), expect=415)


@check(COURSE, "Sửa và xóa bài học")
def _():
    extra = s.teacher.upload(f"chapters/{s.chapter}/lessons", {"title": "Tạm", "content": "Tạm", "position": 9}, expect=201)["id"]
    s.teacher.put(f"lessons/{extra}", {"title": "Đã sửa", "content": "Mới", "position": 9})
    assert s.teacher.get(f"lessons/{extra}")["title"] == "Đã sửa"
    s.teacher.delete(f"lessons/{extra}", expect=204)
    s.teacher.get(f"lessons/{extra}", expect=404)


@check(COURSE, "Thêm và xóa tài liệu của bài học")
def _():
    added = s.teacher.upload(f"lessons/{s.lessons[0]}/materials", {}, field="file", files=(("them.pdf", PDF),))["id"]
    assert len(s.teacher.get(f"lessons/{s.lessons[0]}")["materials"]) == 2
    s.teacher.delete(f"materials/{added}", expect=204)


@check(COURSE, "Xóa khóa nháp")
def _():
    draft = s.teacher.post("courses", {"title": "Nháp"}, expect=201)["id"]
    s.teacher.post(f"courses/{draft}/publish", expect=422)
    s.teacher.delete(f"courses/{draft}", expect=204)
    s.teacher.get(f"courses/{draft}", expect=404)


@check(COURSE, "Xuất bản khóa học")
def _():
    assert s.teacher.post(f"courses/{s.course}/publish")["status"] == "PUBLISHED"
    s.published = s.course


@check(COURSE, "Học viên xem danh sách và mục lục khóa")
def _():
    assert s.student.get("courses?size=1")["total"] > 0
    assert len(s.student.get(f"courses/{s.published}")["lessons"]) == 2


@check(COURSE, "Giảng viên xem khóa của mình, thống kê khóa")
def _():
    assert any(c["id"] == s.course for c in s.teacher.get("courses/mine"))
    assert s.teacher.get("courses/stats")["published"] == 1


# ---------------------------------------------------------------- enrollment
ENROLL = "Enrollment Service"


@check(ENROLL, "Ghi danh khóa học")
def _():
    s.published
    s.student.get(f"lessons/{s.lessons[0]}", expect=403)
    s.enrollment = s.student.post("enrollments", {"courseId": s.published}, expect=201)["id"]
    assert s.student.post("enrollments", {"courseId": s.published}, expect=200)["id"] == s.enrollment


@check(ENROLL, "Hủy ghi danh và ghi danh lại")
def _():
    other = new_user()
    enrollment = other.post("enrollments", {"courseId": s.published}, expect=201)["id"]
    eventually(lambda: other.get(f"lessons/{s.lessons[0]}"))
    other.delete(f"enrollments/{enrollment}", expect=204)
    eventually(lambda: other.get(f"lessons/{s.lessons[0]}", expect=403))
    other.post("enrollments", {"courseId": s.published}, expect=201)
    eventually(lambda: other.get(f"lessons/{s.lessons[0]}"))
    other.delete(f"enrollments/{enrollment}", expect=204)


@check(ENROLL, "Giảng viên xem danh sách học viên của lớp")
def _():
    s.enrollment
    assert s.teacher.get(f"enrollments/courses/{s.course}")["total"] == 1


# ---------------------------------------------------------------- progress
PROGRESS = "Learning Progress Service"


@check(PROGRESS, "Xem bài học và mở tài liệu")
def _():
    s.enrollment
    material = eventually(lambda: s.student.get(f"lessons/{s.lessons[0]}"))["materials"][0]["id"]
    s.link = BASE + s.student.get(f"materials/{material}/url")["url"]
    assert Client().get(s.link, raw=True) == PDF
    Client().get(re.sub(r"exp=\d+", "exp=9999999999", s.link), expect=403)


@check(PROGRESS, "Đánh dấu hoàn thành bài học")
def _():
    s.enrollment
    assert eventually(lambda: s.student.put(f"progress/lessons/{s.lessons[0]}/complete"))["percent"] == 50
    s.half = True
    s.half
    assert s.student.put(f"progress/lessons/{s.lessons[0]}/complete")["completed"] == 1


@check(PROGRESS, "Tính phần trăm tiến độ của khóa")
def _():
    s.half
    s.student.put(f"progress/lessons/{s.lessons[1]}/complete")
    assert s.student.get(f"progress/courses/{s.course}")["percent"] == 100
    s.finished = True


@check(PROGRESS, "Tự ghi nhận hoàn thành khóa")
def _():
    s.finished
    eventually(lambda: s.student.get("enrollments/me")[0]["status"] == "COMPLETED")


@check(PROGRESS, "Giảng viên xem báo cáo tiến độ lớp")
def _():
    s.finished
    # The learner who cancelled leaves the report as soon as Progress has read that event.
    eventually(lambda: s.teacher.get(f"progress/courses/{s.course}/report")["averagePercent"] == 100)


# ---------------------------------------------------------------- assessment
QUIZ = "Assessment Service"


@check(QUIZ, "Tạo bài trắc nghiệm và tự luận")
def _():
    s.published
    multiple = [{"question": f"Câu {n}", "options": ["A", "B", "C"], "correctIndex": 1} for n in (1, 2)]
    s.quiz = eventually(lambda: s.teacher.post("quizzes", {"courseId": s.course, "title": "Trắc nghiệm", "questions": multiple}, expect=201))
    s.essay_quiz = s.teacher.post("quizzes", {"courseId": s.course, "title": "Tự luận", "questions": [
        {"question": "Trình bày CI/CD", "type": "ESSAY"}]}, expect=201)


@check(QUIZ, "Học viên xem đề kiểm tra")
def _():
    s.enrollment
    assert "correctIndex" not in str(eventually(lambda: s.student.get(f"quizzes/{s.quiz['id']}")))
    assert len(s.student.get(f"quizzes?courseId={s.course}")) == 2


@check(QUIZ, "Nộp bài và chấm trắc nghiệm tự động")
def _():
    s.enrollment
    s.key = str(uuid.uuid4())
    result = eventually(lambda: s.student.submit(s.quiz["id"], [1, 0], s.key, expect=201))
    assert result["score"] == 50, f"điểm {result['score']}"
    s.graded = result["id"]
    s.graded
    assert s.student.submit(s.quiz["id"], [1, 0], s.key, expect=200)["id"] == s.graded


@check(QUIZ, "Nộp bài tự luận")
def _():
    s.enrollment
    s.question = s.essay_quiz["questions"][0]["id"]
    sent = eventually(lambda: s.student.submit(s.essay_quiz["id"], [None], essays={s.question: "Tự động build và deploy."}))
    assert sent["status"] == "PENDING_GRADING"
    s.essay = sent["id"]


@check(QUIZ, "Giảng viên xem danh sách bài chờ chấm")
def _():
    s.essay
    assert s.teacher.get(f"quizzes/{s.essay_quiz['id']}/submissions?status=PENDING_GRADING")["total"] == 1


@check(QUIZ, "Giảng viên chấm tự luận kèm nhận xét")
def _():
    grades = [{"questionId": s.question, "score": 80, "feedback": "Rõ ràng"}]
    assert s.teacher.put(f"submissions/{s.essay}/grade", {"grades": grades})["score"] == 80
    s.marked = True


@check(QUIZ, "Học viên xem kết quả và nhận xét")
def _():
    s.marked
    assert s.student.get(f"submissions/{s.essay}")["essays"][0]["feedback"] == "Rõ ràng"
    assert len(s.student.get("submissions/me")) == 2


@check(QUIZ, "Thống kê điểm của lớp")
def _():
    s.graded
    assert s.teacher.get(f"quizzes/{s.quiz['id']}/stats")["average"] == 50


# ---------------------------------------------------------------- notifications
NOTICE = "Notification Service"


@check(NOTICE, "Thông báo ghi danh")
def _():
    s.enrollment
    notified(s.student, "enrollment.created")


@check(NOTICE, "Thông báo hoàn thành khóa học")
def _():
    s.finished
    notified(s.student, "course.completed")


@check(NOTICE, "Thông báo kết quả bài kiểm tra")
def _():
    s.graded
    notified(s.student, "assessment.graded")


@check(NOTICE, "Thông báo cho giảng viên khi có bài cần chấm")
def _():
    s.essay
    notified(s.teacher, "assessment.submitted")


@check(NOTICE, "Đánh dấu thông báo đã đọc")
def _():
    s.enrollment
    notice = s.student.get("notifications/me")["items"][0]["id"]
    s.student.patch(f"notifications/{notice}/read", expect=204)
    assert next(n for n in s.student.get("notifications/me")["items"] if n["id"] == notice)["read"]


if __name__ == "__main__":
    LIST.run()
    sys.exit(LIST.finish("tính năng"))
