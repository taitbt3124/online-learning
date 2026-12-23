import os
import json
import urllib.request
import uuid

BASE = "http://localhost:" + os.getenv("WEB_PORT", "8088") + "/api/"
def ident(n):
    return "00000000-0000-0000-0000-" + str(n).zfill(12)
def call(path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=15) as response:
        return json.load(response)
student, course, lesson, question = map(ident, (1, 3, 4, 5))
assert any(c["id"] == course for c in call("course"))
assert call("enrollment", {"userId": student, "courseId": course})["active"]
payload = {"userId": student, "courseId": course, "lessonId": lesson}
call("progress", payload)
call("progress", payload)
assert sum(p["lessonId"] == lesson for p in call("progress/" + student)) == 1
submission = {"userId": student, "answer": 0, "requestId": str(uuid.uuid4())}
result = call("assessment/" + question + "/submit", submission)
assert result["score"] == 100
assert call("assessment/" + question + "/submit", submission)["id"] == result["id"]
print("Business smoke checks passed.")
