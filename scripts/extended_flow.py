"""Exercise the course, enrollment, progress, quiz and notification flow on a running stack."""
import json
import os
import time
import uuid
import urllib.error
import urllib.request

BASE = "http://localhost:" + os.getenv("WEB_PORT", "8088") + "/api/"


def call(path, data=None, method=None, headers=None):
    body = None if data is None else json.dumps(data).encode()
    request = urllib.request.Request(
        BASE + path, data=body, method=method,
        headers={"Content-Type": "application/json", **(headers or {})}
    )
    with urllib.request.urlopen(request, timeout=15) as response:
        raw = response.read()
        return json.loads(raw) if raw else None


def upload_lesson(course, title, content, chapter):
    boundary = "LearningTest" + uuid.uuid4().hex
    fields = {"title": title, "content": content, "chapterId": chapter, "position": "0"}
    parts = []
    for key, value in fields.items():
        parts.append(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + key +
                      "\"\r\n\r\n" + value + "\r\n").encode())
    pdf = b"%PDF-1.4\n1 0 obj <</Type/Catalog/Pages 2 0 R>> endobj\n2 0 obj <</Type/Pages/Count 0/Kids[]>> endobj\n%%EOF\n"
    parts.append(("--" + boundary + '\r\nContent-Disposition: form-data; name="files"; filename="lesson.pdf"'
                  + "\r\nContent-Type: application/pdf\r\n\r\n").encode() + pdf + b"\r\n")
    parts.append(("--" + boundary + "--\r\n").encode())
    req = urllib.request.Request(BASE + "course/" + course + "/lessons", data=b"".join(parts),
        headers={"Content-Type": "multipart/form-data; boundary=" + boundary})
    with urllib.request.urlopen(req, timeout=20) as response:
        return json.load(response)


def eventually(check, seconds=30):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        result = check()
        if result:
            return result
        time.sleep(1)
    raise AssertionError("Timed out waiting for asynchronous event")


student = call("user", {"name": "Học viên " + str(uuid.uuid4())[:8], "role": "STUDENT"})["id"]
teacher = call("user", {"name": "Giảng viên demo", "role": "TEACHER"})["id"]
course = call("course", {"title": "Khóa học kiểm thử", "instructor": teacher})["id"]
chapter = call("course/" + course + "/chapters", {"title": "Chương 1", "position": 0})["id"]
lesson = upload_lesson(course, "Bài 1", "Nội dung", chapter)["id"]
assert call("course/" + course + "/publish", {})["status"] == "PUBLISHED"
call("enrollment", {"userId": student, "courseId": course})


def retry(action, seconds=20):
    deadline = time.monotonic() + seconds
    while True:
        try:
            return action()
        except urllib.error.HTTPError:
            if time.monotonic() > deadline:
                raise
            time.sleep(1)


retry(lambda: call("progress", {"userId": student, "courseId": course, "lessonId": lesson}))
summary = call("progress/" + student + "/courses/" + course)
assert summary["percent"] == 100
quiz = retry(lambda: call("assessment/quizzes", {
    "courseId": course, "title": "Quiz demo", "questions": [
        {"question": "Chọn một", "options": ["A", "B"], "correctIndex": 0},
        {"question": "Chọn hai", "options": ["A", "B"], "correctIndex": 1}
    ]
}))["id"]
key = str(uuid.uuid4())
payload = {"studentId": student, "answers": [0, 1]}
result = call("assessment/quizzes/" + quiz + "/submissions", payload, headers={"Idempotency-Key": key})
assert result["score"] == 100
assert call("assessment/quizzes/" + quiz + "/submissions", payload, headers={"Idempotency-Key": key})["id"] == result["id"]
assert call("assessment/submissions/student/" + student)[0]["id"] == result["id"]
eventually(lambda: any(e["status"] == "COMPLETED" for e in call("enrollment/student/" + student)))
notices = eventually(lambda: (n if len(n := call("notification/" + student)) >= 3 else None))
call("notification/" + notices[0]["eventId"] + "/read?user=" + student, method="PATCH")
assert any(n["eventId"] == notices[0]["eventId"] and n["read"] for n in call("notification/" + student))
print("Extended business flow passed.")
