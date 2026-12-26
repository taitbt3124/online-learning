"""Smoke test run after every deploy: login, catalog, enrollment, progress, quiz. Exits non-zero on failure."""
import uuid

from client import COURSE, LESSON, QUIZ, Client, eventually, new_user, setting, login

Client().get("courses", expect=401)
demo = setting("DEMO_USERS_PASSWORD")
student = login("student@demo.local", demo) if demo else new_user(name="Smoke test")
assert student.get("users/me")["role"] == "STUDENT"
assert any(c["id"] == COURSE for c in student.get("courses?size=100")["items"])
assert student.post("enrollments", {"courseId": COURSE})["status"] in ("ACTIVE", "COMPLETED")
assert eventually(lambda: student.put(f"progress/lessons/{LESSON}/complete"))["percent"] == 100
key = str(uuid.uuid4())
result = eventually(lambda: student.submit(QUIZ, [0], key))
assert result["score"] == 100
assert student.submit(QUIZ, [0], key, expect=200)["id"] == result["id"]
print("Business smoke checks passed.")
