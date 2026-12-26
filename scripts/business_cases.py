import json
import time
import uuid
import urllib.request
import urllib.error

BASE = "http://localhost:8088/api"

COURSE = "00000000-0000-0000-0000-000000000003"
LESSON = "00000000-0000-0000-0000-000000000004"
QUIZ = "00000000-0000-0000-0000-000000000005"


def call(path, data=None, method=None, expected=200, headers=None):
    payload = None

    if data is not None:
        payload = json.dumps(data).encode("utf-8")

    request = urllib.request.Request(
        BASE + path,
        data=payload,
        headers={"Content-Type": "application/json", **(headers or {})},
        method=method
    )

    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            status = response.status
            body = response.read().decode("utf-8")
    except urllib.error.HTTPError as error:
        status = error.code
        body = error.read().decode("utf-8")

    assert status == expected, (
        f"{path}: expected {expected}, got {status}: {body}"
    )

    if status == 200 and body:
        return json.loads(body)

    return None


def eventually(action, seconds=20):
    """Projections in Progress and Assessment are updated by events, so wait for them."""
    deadline = time.monotonic() + seconds
    while True:
        try:
            return action()
        except AssertionError:
            if time.monotonic() > deadline:
                raise
            time.sleep(1)


student = call("/user", {
    "name": "Học viên kiểm thử " + str(uuid.uuid4())[:8],
    "role": "STUDENT"
})

student_id = student["id"]

enrollment = {
    "userId": student_id,
    "courseId": COURSE
}

progress = {
    "userId": student_id,
    "courseId": COURSE,
    "lessonId": LESSON
}

call("/progress", progress, expected=400)
print("TC01 PASS - Chua ghi danh")

first = call("/enrollment", enrollment)
second = call("/enrollment", enrollment)

assert first["active"] is True
assert second["active"] is True
print("TC02 PASS - Ghi danh lap")

eventually(lambda: call("/progress", progress))
call("/progress", progress)

records = call("/progress/" + student_id)

matching = [
    item for item in records
    if item["lessonId"] == LESSON
]

assert len(matching) == 1
print("TC03 PASS - Khong trung tien do")

key = {"Idempotency-Key": str(uuid.uuid4())}
submission = {"studentId": student_id, "answers": [0]}
result1 = call("/assessment/quizzes/" + QUIZ + "/submissions", submission, headers=key)
result2 = call("/assessment/quizzes/" + QUIZ + "/submissions", submission, headers=key)

assert result1["score"] == 100
assert result1["id"] == result2["id"]
print("TC04 PASS - Khong cham trung")

call("/assessment/quizzes/" + QUIZ + "/submissions", {"studentId": student_id, "answers": [99]},
     expected=400, headers={"Idempotency-Key": str(uuid.uuid4())})

print("TC05 PASS - Dap an ngoai pham vi")

# Học viên ở TC03 đã hoàn thành khóa một bài, nên dùng học viên khác để kiểm tra hủy.
other_id = call("/user", {"name": "Học viên hủy " + str(uuid.uuid4())[:8], "role": "STUDENT"})["id"]
call("/enrollment", {"userId": other_id, "courseId": COURSE})
call("/enrollment/" + other_id + "/" + COURSE, method="DELETE")
time.sleep(3)  # let enrollment.cancelled reach the Progress projection
call("/progress", {"userId": other_id, "courseId": COURSE, "lessonId": LESSON}, expected=400)
print("TC06 PASS - Huy ghi danh")

print("All business cases passed.")