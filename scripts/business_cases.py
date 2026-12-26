"""Business rules and error codes from the design (section 11), one line per case."""
import uuid

from client import PASSWORD, Client, admin, eventually, new_course, new_user

root = admin()
teacher = new_user("INSTRUCTOR", by=root)
student = new_user()
course, _, (first, second) = new_course(teacher, lessons=2)


def case(number, name):
    print(f"TC{number:02d} PASS - {name}")


eventually(lambda: student.put(f"progress/lessons/{first}/complete", expect=403))
case(1, "Chưa ghi danh thì không cập nhật được tiến độ (403)")

one = student.post("enrollments", {"courseId": course}, expect=201)
two = student.post("enrollments", {"courseId": course}, expect=200)
assert one["id"] == two["id"]
case(2, "Ghi danh lặp trả bản ghi cũ")

eventually(lambda: student.put(f"progress/lessons/{first}/complete", expect=200))
again = student.put(f"progress/lessons/{first}/complete", expect=200)
assert again["completed"] == 1 and again["percent"] == 50
case(3, "Tiến độ không bị ghi lặp")

quiz = eventually(lambda: teacher.post("quizzes", {"courseId": course, "title": "Quiz", "questions": [
    {"question": "Chọn một", "options": ["A", "B"], "correctIndex": 0}]}, expect=201))
assert "correctIndex" not in str(quiz)
key = str(uuid.uuid4())
result = eventually(lambda: student.submit(quiz["id"], [0], key, expect=201))
assert result["score"] == 100
assert student.submit(quiz["id"], [0], key, expect=200)["id"] == result["id"]
student.submit(quiz["id"], [1], key, expect=409)
assert len(student.get("submissions/me")) == 1
case(4, "Nộp lặp không chấm hai lần, cùng key khác nội dung trả 409")

student.submit(quiz["id"], [99], expect=400)
student.submit(quiz["id"], [], expect=400)
case(5, "Đáp án ngoài phạm vi (400)")

other = new_user()
enrollment = other.post("enrollments", {"courseId": course}, expect=201)["id"]
eventually(lambda: other.put(f"progress/lessons/{first}/complete", expect=200))
student.delete(f"enrollments/{enrollment}", expect=403)
other.delete(f"enrollments/{enrollment}", expect=204)
other.delete(f"enrollments/{enrollment}", expect=204)
eventually(lambda: other.put(f"progress/lessons/{second}/complete", expect=403))
eventually(lambda: other.get(f"lessons/{first}", expect=403))
renewed = other.post("enrollments", {"courseId": course}, expect=201)
assert renewed["id"] == enrollment
eventually(lambda: other.put(f"progress/lessons/{second}/complete", expect=200))
case(6, "Hủy ghi danh thu hồi quyền học, ghi danh lại khôi phục")

eventually(lambda: student.put(f"progress/lessons/{second}/complete", expect=200))
eventually(lambda: student.get("enrollments/me")[0]["status"] == "COMPLETED")
student.delete(f"enrollments/{one['id']}", expect=409)
case(7, "Khóa đã hoàn thành không hủy được (409)")

draft, chapter, _ = new_course(teacher, publish=False, lessons=0)
teacher.post(f"courses/{draft}/publish", expect=422)
student.post("enrollments", {"courseId": draft}, expect=409)
student.post("enrollments", {"courseId": str(uuid.uuid4())}, expect=404)
student.put(f"progress/lessons/{uuid.uuid4()}/complete", expect=404)
case(8, "Khóa nháp hoặc không tồn tại (422, 409, 404)")

fields = {"title": "Bài", "content": "Nội dung"}
teacher.upload(f"chapters/{chapter}/lessons", fields, files=(), expect=422)
teacher.upload(f"chapters/{chapter}/lessons", fields, files=(("virus.exe", b"MZ" * 20),), expect=415)
teacher.upload(f"chapters/{chapter}/lessons", fields, files=(("gia-mao.pdf", b"<html></html>"),), expect=415)
teacher.post(f"courses/{course}/chapters", {"title": "Muộn", "position": 1}, expect=409)
case(9, "Tài liệu thiếu, sai định dạng, sửa khóa đã xuất bản (422, 415, 409)")

Client().post("auth/register", {"email": student.user["email"], "password": PASSWORD, "fullName": "Trùng"}, expect=409)
Client().post("auth/login", {"email": student.user["email"], "password": "sai-mat-khau"}, expect=401)
pair = Client().post("auth/login", {"email": student.user["email"], "password": PASSWORD})
fresh = Client().post("auth/refresh", {"refreshToken": pair["refreshToken"]})
Client().post("auth/refresh", {"refreshToken": pair["refreshToken"]}, expect=401)
Client().post("auth/logout", {"refreshToken": fresh["refreshToken"]}, expect=204)
Client().post("auth/refresh", {"refreshToken": fresh["refreshToken"]}, expect=401)
root.patch(f"users/{other.id}/status", {"enabled": False})
Client().post("auth/login", {"email": other.user["email"], "password": PASSWORD}, expect=401)
case(10, "Email trùng, sai mật khẩu, refresh token dùng lại, tài khoản bị khóa")
print("All business cases passed.")
