"""Checks every "Không" cell of the permission table (design section 13) against the running stack."""
import uuid

from client import COURSE, LESSON, QUIZ, Client, admin, eventually, new_course, new_user

root = admin()
owner = new_user("INSTRUCTOR", by=root)
stranger = new_user("INSTRUCTOR", by=root)
student = new_user()
course, chapter, (lesson,) = new_course(owner)
draft, draft_chapter, _ = new_course(owner, publish=False)
quiz_body = {"courseId": course, "title": "Quiz", "questions": [{"question": "Q", "options": ["A", "B"], "correctIndex": 0}]}
quiz = eventually(lambda: owner.post("quizzes", quiz_body))["id"]
student.post("enrollments", {"courseId": course})
submission = eventually(lambda: student.submit(quiz, [0]))["id"]
enrollment = student.get("enrollments/me")[0]["id"]
some = str(uuid.uuid4())
key = {"Idempotency-Key": some}
grade = {"grades": []}
checks = 0


def denied(who, method, path, body=None, headers=None, expect=403):
    global checks
    who.call(method, path, body, expect=expect, headers=headers)
    checks += 1


learner_only = [
    ("POST", "enrollments", {"courseId": COURSE}, None), ("DELETE", f"enrollments/{enrollment}", None, None),
    ("GET", "enrollments/me", None, None), ("PUT", f"progress/lessons/{LESSON}/complete", None, None),
    ("GET", f"progress/courses/{COURSE}", None, None), ("POST", f"quizzes/{QUIZ}/submissions", {"answers": [0]}, key),
    ("GET", "submissions/me", None, None)]
authoring = [
    ("POST", "courses", {"title": "X"}, None), ("PUT", f"courses/{course}", {"title": "X"}, None),
    ("DELETE", f"courses/{draft}", None, None), ("POST", f"courses/{draft}/chapters", {"title": "X", "position": 0}, None),
    ("POST", f"courses/{draft}/publish", {}, None), ("PUT", f"lessons/{lesson}", {"title": "X", "content": "X", "position": 0}, None),
    ("DELETE", f"lessons/{lesson}", None, None), ("POST", "quizzes", quiz_body, None)]
teaching = [
    ("GET", f"enrollments/courses/{course}", None, None), ("GET", f"enrollments/courses/{course}/stats", None, None),
    ("GET", f"progress/courses/{course}/report", None, None), ("GET", f"quizzes/{quiz}/submissions", None, None),
    ("GET", f"quizzes/{quiz}/stats", None, None), ("PUT", f"submissions/{submission}/grade", grade, None)]
accounts = [
    ("GET", "users", None, None), ("GET", "users/stats", None, None), ("GET", "courses/all", None, None),
    ("PATCH", f"users/{student.id}/role", {"role": "ADMIN"}, None), ("PATCH", f"users/{student.id}/status", {"enabled": False}, None)]

for request in learner_only:
    denied(owner, *request)
    denied(root, *request)
for request in authoring:
    denied(student, *request)
    denied(root, *request)
    if request[1] != "courses":
        denied(stranger, *request)
for request in teaching:
    denied(student, *request)
    denied(stranger, *request)
for request in accounts:
    denied(student, *request)
    denied(owner, *request)
denied(student, "POST", "users/lookup", {"ids": []})
denied(student, "GET", "courses/mine")
denied(student, "GET", "courses/stats")
denied(student, "GET", f"courses/{draft}")
denied(stranger, "GET", f"courses/{draft}")
denied(stranger, "GET", f"lessons/{lesson}")
denied(stranger, "GET", f"submissions/{submission}")
outsider = new_user()
denied(outsider, "GET", f"lessons/{lesson}")
denied(outsider, "GET", f"quizzes/{quiz}")
denied(outsider, "GET", f"submissions/{submission}")
denied(outsider, "DELETE", f"enrollments/{enrollment}")
for who in (owner, stranger, student):
    try:
        who.upload(f"chapters/{draft_chapter}/lessons", {"title": "X", "content": "X"}, expect=201 if who is owner else 403)
    finally:
        checks += 1

for request in learner_only + authoring + teaching + accounts + [("GET", "users/me", None, None), ("GET", "notifications/me", None, None)]:
    denied(Client(), *request, expect=401)
    denied(Client(student.token[:-6] + "AAAAAA"), *request, expect=401)
assert root.get(f"enrollments/courses/{course}")["total"] == 1
assert root.get(f"lessons/{lesson}")["id"] == lesson
print(f"Authorization matrix passed ({checks} checks).")
