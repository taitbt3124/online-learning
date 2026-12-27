"""Demonstrates automatic compensation: Progress fails to store one enrollment, so Enrollment cancels it everywhere.

A temporary database rule makes Progress refuse only the test learner created here; it is removed at the end.
Run on the server, in the project folder: python3 scripts/compensation_demo.py
"""
import base64
import json
import subprocess
import time
import urllib.request

from client import admin, eventually, new_course, new_user, setting

RULE = "demo_refuse_learner"
DLQ = "progress.events.dlq"


def sql(statement):
    subprocess.run(["docker", "compose", "exec", "-T", "postgres", "sh", "-c",
                    'psql -v ON_ERROR_STOP=1 -q -U "$POSTGRES_USER" -d progressdb'],
                   input=statement, text=True, check=True, capture_output=True)


def rabbit(path, method="GET"):
    login = f"{setting('RABBIT_USER', 'learning')}:{setting('RABBIT_PASSWORD')}"
    request = urllib.request.Request(f"http://127.0.0.1:{setting('RABBIT_UI_PORT', '15672')}/api/queues/%2F/{path}", method=method,
                                     headers={"Authorization": "Basic " + base64.b64encode(login.encode()).decode()})
    with urllib.request.urlopen(request, timeout=10) as response:
        content = response.read()
        return json.loads(content) if content else None


def say(text):
    print(f"[{time.strftime('%T')}] {text}", flush=True)


def status():
    return next(e["status"] for e in student.get("enrollments/me") if e["courseId"] == course)


teacher = new_user("INSTRUCTOR", by=admin())
student = new_user(name="Diễn tập bù trừ")
course, _, (lesson,) = new_course(teacher, title="Khóa diễn tập bù trừ")
eventually(lambda: student.put(f"progress/lessons/{lesson}/complete", expect=403))
letters = rabbit(DLQ)["messages"]

sql(f"ALTER TABLE active_enrollments ADD CONSTRAINT {RULE} CHECK (NOT (active AND student_id = '{student.id}')) NOT VALID")
try:
    say("Progress now refuses this learner")
    student.post("enrollments", {"courseId": course}, expect=201)
    trace = student.correlation
    say(f"Enrolled, status {status()} (correlation {trace})")
    eventually(lambda: student.get(f"lessons/{lesson}", expect=200))
    say("Course opened the lesson, Progress is failing")
    eventually(lambda: status() == "CANCELLED")
    say("Enrollment was cancelled automatically")
    eventually(lambda: student.get(f"lessons/{lesson}", expect=403))
    say("Course closed the lesson again")
    notice = eventually(lambda: next((n["message"] for n in student.get("notifications/me")["items"] if "không thành công" in n["message"]), False))
    say(f"The learner was told: {notice}")
finally:
    sql(f"ALTER TABLE active_enrollments DROP CONSTRAINT IF EXISTS {RULE}")

student.post("enrollments", {"courseId": course}, expect=201)
eventually(lambda: student.put(f"progress/lessons/{lesson}/complete", expect=200))
say("After the repair the learner enrolls again and can study")

# The failed message stays in the DLQ for an operator. Remove it only when it is certainly the one created here.
eventually(lambda: rabbit(DLQ)["messages"] > letters, seconds=15)
if letters == 0 and rabbit(DLQ)["messages"] == 1:
    rabbit(DLQ + "/contents", "DELETE")
    say(f"Removed the demo message from {DLQ}")
else:
    say(f"{DLQ} held other messages, nothing removed. See docs/runbook.md")
print("Compensation demo passed.")
