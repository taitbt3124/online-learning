"""Full story across the six services: publish, enroll, study, essay quiz, grading, notifications, materials."""
import re

from client import BASE, PDF, Client, admin, eventually, new_course, new_user

root = admin()
teacher = new_user("INSTRUCTOR", "Giảng viên demo", by=root)
student = new_user(name="Học viên demo")
course, _, (lesson,) = new_course(teacher, "Khóa học luồng đầy đủ")

student.post("enrollments", {"courseId": course}, expect=201)
content = eventually(lambda: student.get(f"lessons/{lesson}"))
material = content["materials"][0]["id"]
url = BASE + student.get(f"materials/{material}/url")["url"]
anonymous = Client()
assert anonymous.get(url, raw=True) == PDF
assert anonymous.get(url, raw=True, headers={"Range": "bytes=0-3"}, expect=206) == b"%PDF"
anonymous.get(re.sub(r"exp=\d+", "exp=9999999999", url), expect=403)

assert eventually(lambda: student.put(f"progress/lessons/{lesson}/complete"))["percent"] == 100
quiz = eventually(lambda: teacher.post("quizzes", {"courseId": course, "title": "Quiz tự luận", "questions": [
    {"question": "Chọn một", "options": ["A", "B"], "correctIndex": 0},
    {"question": "Trình bày CI/CD", "type": "ESSAY"}]}))
essay = quiz["questions"][1]["id"]
sent = eventually(lambda: student.submit(quiz["id"], [0, None], essays={essay: "Tự động build, test và deploy."}))
assert sent["status"] == "PENDING_GRADING" and sent["score"] is None
eventually(lambda: any(n["type"] == "assessment.submitted" for n in teacher.get("notifications/me")["items"]))
assert teacher.get(f"quizzes/{quiz['id']}/submissions?status=PENDING_GRADING")["total"] == 1
teacher.put(f"submissions/{sent['id']}/grade", {"grades": [{"questionId": essay, "score": 101, "feedback": "x"}]}, expect=400)
grade = {"grades": [{"questionId": essay, "score": 80, "feedback": "Rõ ràng"}]}
assert teacher.put(f"submissions/{sent['id']}/grade", grade)["score"] == 90
assert student.get(f"submissions/{sent['id']}")["essays"][0]["feedback"] == "Rõ ràng"
assert teacher.get(f"quizzes/{quiz['id']}/stats")["average"] == 90

eventually(lambda: student.get("enrollments/me")[0]["status"] == "COMPLETED")
wanted = {"enrollment.created", "course.completed", "assessment.graded"}
eventually(lambda: wanted <= {n["type"] for n in student.get("notifications/me")["items"]})
notice = student.get("notifications/me")["items"][0]["id"]
teacher.patch(f"notifications/{notice}/read", expect=404)
student.patch(f"notifications/{notice}/read", expect=204)
assert next(n for n in student.get("notifications/me")["items"] if n["id"] == notice)["read"]
assert teacher.get(f"progress/courses/{course}/report")["averagePercent"] == 100
assert teacher.get(f"enrollments/courses/{course}/stats")["completed"] == 1
print("Extended business flow passed.")
