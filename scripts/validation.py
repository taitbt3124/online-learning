"""Sends invalid input for every validation rule and checks the status code: python3 scripts/validation.py"""
import sys
import uuid

from checklist import Checklist, Shared
from client import PASSWORD, Client, admin, eventually, new_course, new_user

s = Shared()
LIST = Checklist()
ACCOUNT, COURSE, ENROLL, QUIZ, SUBMIT, COMMON = (
    "Validate: " + name for name in ("Tài khoản", "Khóa học", "Ghi danh", "Bài kiểm tra", "Nộp và chấm bài", "Quy tắc chung"))


@LIST.check("Validate: Chuẩn bị dữ liệu", "Tạo tài khoản, khóa học và bài nộp hợp lệ")
def _():
    s.root = admin()
    s.teacher, s.student = new_user("INSTRUCTOR", by=s.root), new_user()
    s.course, _, _ = new_course(s.teacher, "Khóa kiểm tra validate")
    s.draft, s.chapter, (lesson,) = new_course(s.teacher, "Khóa nháp kiểm tra validate", publish=False)
    s.material = s.teacher.get(f"lessons/{lesson}")["materials"][0]["id"]
    s.student.post("enrollments", {"courseId": s.course}, expect=201)
    s.quiz = eventually(lambda: s.teacher.post("quizzes", quiz(), expect=201))["id"]
    essay = s.teacher.post("quizzes", {"courseId": s.course, "title": "Tự luận", "questions": [{"question": "Q", "type": "ESSAY"}]})
    s.essay, s.question = essay["id"], essay["questions"][0]["id"]
    s.scored = eventually(lambda: s.student.submit(s.quiz, [0]))["id"]
    s.waiting = s.student.submit(s.essay, [None], essays={s.question: "Bài làm"})["id"]


def quiz(**question):
    return {"courseId": s.course, "title": "Quiz", "questions": [
        {"question": "Câu hỏi", "options": ["A", "B"], "correctIndex": 0, **question}]}


def rule(group, name, expect, action):
    """The action gets the expected status, which the client compares with the answer."""
    LIST.check(group, f"{name} ({expect})")(lambda: action(expect))


def register(name, **changes):
    rule(ACCOUNT, name, 400, lambda status: Client().post("auth/register", {
        "email": f"validate-{uuid.uuid4().hex[:12]}@example.com", "password": PASSWORD, "fullName": "Người thử", **changes}, expect=status))


register("Email sai dạng", email="abc")
register("Email trống", email="")
register("Thiếu email", email=None)
register("Mật khẩu 7 ký tự", password="1234567")
register("Mật khẩu 73 byte", password="a" * 73)
register("Họ tên trống", fullName="  ")
register("Họ tên 121 ký tự", fullName="a" * 121)
rule(ACCOUNT, "Đổi mật khẩu: mật khẩu cũ sai", 400, lambda status: s.student.put(
    "users/me/password", {"oldPassword": "sai-mat-khau", "newPassword": PASSWORD}, expect=status))
rule(ACCOUNT, "Đổi mật khẩu: mật khẩu mới quá ngắn", 400, lambda status: s.student.put(
    "users/me/password", {"oldPassword": PASSWORD, "newPassword": "1"}, expect=status))
rule(ACCOUNT, "Vai trò không tồn tại", 400, lambda status: s.root.patch(f"users/{s.student.id}/role", {"role": "BOSS"}, expect=status))
rule(ACCOUNT, "Khóa tài khoản: thiếu trạng thái", 400, lambda status: s.root.patch(f"users/{s.student.id}/status", {}, expect=status))
rule(ACCOUNT, "Quản trị tự đổi vai trò của mình", 409, lambda status: s.root.patch(
    f"users/{s.root.id}/role", {"role": "STUDENT"}, expect=status))


def new_lesson(name, expect, files=None, **changes):
    options = {} if files is None else {"files": files}
    rule(COURSE, name, expect, lambda status: s.teacher.upload(
        f"chapters/{s.chapter}/lessons", {"title": "Bài", "content": "Nội dung", **changes}, expect=status, **options))


rule(COURSE, "Tên khóa trống", 400, lambda status: s.teacher.post("courses", {"title": " "}, expect=status))
rule(COURSE, "Tên khóa 201 ký tự", 400, lambda status: s.teacher.post("courses", {"title": "a" * 201}, expect=status))
rule(COURSE, "Mô tả quá dài", 400, lambda status: s.teacher.post("courses", {"title": "X", "description": "a" * 100_000}, expect=status))
rule(COURSE, "Tên chương trống", 400, lambda status: s.teacher.post(
    f"courses/{s.draft}/chapters", {"title": "", "position": 0}, expect=status))
rule(COURSE, "Vị trí chương âm", 400, lambda status: s.teacher.post(
    f"courses/{s.draft}/chapters", {"title": "X", "position": -1}, expect=status))
new_lesson("Tên bài học trống", 400, title=" ")
new_lesson("Nội dung bài học trống", 400, content=" ")
new_lesson("Bài học không có tài liệu", 422, files=())
new_lesson("Tài liệu rỗng", 422, files=(("a.pdf", b""),))
new_lesson("Tài liệu sai định dạng", 415, files=(("virus.exe", b"MZ" * 20),))
new_lesson("Tệp giả PDF", 415, files=(("gia-mao.pdf", b"<html></html>"),))
rule(COURSE, "Xóa tài liệu cuối cùng của bài", 409, lambda status: s.teacher.delete(f"materials/{s.material}", expect=status))

rule(ENROLL, "Thiếu mã khóa học", 400, lambda status: s.student.post("enrollments", {}, expect=status))
rule(ENROLL, "Khóa chưa xuất bản", 409, lambda status: s.student.post("enrollments", {"courseId": s.draft}, expect=status))
rule(ENROLL, "Khóa không tồn tại", 404, lambda status: s.student.post("enrollments", {"courseId": str(uuid.uuid4())}, expect=status))


def new_quiz(name, title="Quiz", questions=None, **question):
    def send(status):
        body = {**quiz(**question), "title": title}
        s.teacher.post("quizzes", body if questions is None else {**body, "questions": questions}, expect=status)
    rule(QUIZ, name, 400, send)


new_quiz("Không có câu hỏi", questions=[])
new_quiz("Tên bài trống", title="")
new_quiz("Nội dung câu hỏi trống", question=" ")
new_quiz("Chỉ có 1 lựa chọn", options=["A"])
new_quiz("Có 11 lựa chọn", options=[str(n) for n in range(11)])
new_quiz("Lựa chọn trùng nhau", options=["A", "a"])
new_quiz("Đáp án đúng ngoài phạm vi", correctIndex=5)
new_quiz("Thiếu đáp án đúng", correctIndex=None)
new_quiz("Loại câu hỏi không hợp lệ", type="ABC")


def grade(name, score):
    rule(SUBMIT, name, 400, lambda status: s.teacher.put(f"submissions/{s.waiting}/grade", {
        "grades": [{"questionId": s.question, "score": score, "feedback": ""}]}, expect=status))


rule(SUBMIT, "Thiếu Idempotency-Key", 400, lambda status: s.student.post(f"quizzes/{s.quiz}/submissions", {"answers": [0]}, expect=status))
rule(SUBMIT, "Idempotency-Key sai dạng", 400, lambda status: s.student.submit(s.quiz, [0], "abc", expect=status))
rule(SUBMIT, "Thiếu câu trả lời", 400, lambda status: s.student.submit(s.quiz, [], expect=status))
rule(SUBMIT, "Câu trả lời ngoài phạm vi", 400, lambda status: s.student.submit(s.quiz, [99], expect=status))
rule(SUBMIT, "Bỏ trống câu tự luận", 400, lambda status: s.student.submit(s.essay, [None], essays={s.question: " "}, expect=status))
grade("Điểm âm", -1)
grade("Điểm trên 100", 101)
grade("Thiếu điểm", None)
rule(SUBMIT, "Chấm tay bài chỉ có trắc nghiệm", 409, lambda status: s.teacher.put(
    f"submissions/{s.scored}/grade", {"grades": []}, expect=status))
rule(SUBMIT, "Lọc theo trạng thái không hợp lệ", 400, lambda status: s.teacher.get(
    f"quizzes/{s.quiz}/submissions?status=ABC", expect=status))

rule(COMMON, "Dữ liệu không phải JSON", 400, lambda status: Client().call(
    "POST", "auth/login", b"{x", headers={"Content-Type": "application/json"}, expect=status))
rule(COMMON, "Số trang âm", 400, lambda status: s.student.get("courses?page=-1", expect=status))
rule(COMMON, "Kích thước trang trên 100", 400, lambda status: s.student.get("courses?size=101", expect=status))
rule(COMMON, "Số trang là chữ", 400, lambda status: s.student.get("courses?page=abc", expect=status))
rule(COMMON, "Mã không phải UUID", 400, lambda status: s.student.get("courses/abc", expect=status))

if __name__ == "__main__":
    LIST.run()
    sys.exit(LIST.finish("mục"))
