"""Read-mostly smoke test used after every deploy. Exits non-zero on failure."""
import json
import os
import time
import urllib.error
import urllib.request
import uuid

BASE = "http://localhost:" + os.getenv("WEB_PORT", "8088") + "/api/"


def ident(n):
    return "00000000-0000-0000-0000-" + str(n).zfill(12)


def call(path, body=None, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data,
                                 headers={"Content-Type": "application/json", **(headers or {})})
    with urllib.request.urlopen(req, timeout=15) as response:
        return json.load(response)


def eventually(action, seconds=20):
    """Projections are updated asynchronously; retry until they catch up."""
    deadline = time.monotonic() + seconds
    while True:
        try:
            return action()
        except (urllib.error.HTTPError, AssertionError):
            if time.monotonic() > deadline:
                raise
            time.sleep(1)


student, course, lesson, quiz = map(ident, (1, 3, 4, 5))
assert any(c["id"] == course for c in call("course"))
assert call("enrollment", {"userId": student, "courseId": course})["active"]
payload = {"userId": student, "courseId": course, "lessonId": lesson}
eventually(lambda: call("progress", payload))
call("progress", payload)
assert sum(p["lessonId"] == lesson for p in call("progress/" + student)) == 1
key = {"Idempotency-Key": str(uuid.uuid4())}
answer = {"studentId": student, "answers": [0]}
result = eventually(lambda: call("assessment/quizzes/" + quiz + "/submissions", answer, key))
assert result["score"] == 100
assert call("assessment/quizzes/" + quiz + "/submissions", answer, key)["id"] == result["id"]
print("Business smoke checks passed.")
