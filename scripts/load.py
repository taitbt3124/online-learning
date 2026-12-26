"""Creates real traffic for the dashboards: python3 scripts/load.py [SECONDS] [WORKERS]. Prints latency percentiles."""
import collections
import random
import statistics
import sys
import threading
import time
import uuid

from client import COURSE, LESSON, QUIZ, eventually, new_user

seconds, workers = int(sys.argv[1]) if len(sys.argv) > 1 else 45, int(sys.argv[2]) if len(sys.argv) > 2 else 8
student = new_user(name="Tạo tải")
student.post("enrollments", {"courseId": COURSE})
eventually(lambda: student.get(f"lessons/{LESSON}"))
eventually(lambda: student.submit(QUIZ, [0]))
actions = [lambda c: c.get("courses", expect=ANY), lambda c: c.get(f"courses/{COURSE}", expect=ANY), lambda c: c.get(f"lessons/{LESSON}", expect=ANY),
           lambda c: c.put(f"progress/lessons/{LESSON}/complete", expect=ANY), lambda c: c.submit(QUIZ, [random.randint(0, 2)], expect=ANY),
           lambda c: c.get("notifications/me", expect=ANY), lambda c: c.post("enrollments", {"courseId": COURSE}, expect=ANY),
           lambda c: c.get(f"courses/{uuid.uuid4()}", expect=ANY)]
ANY = tuple(range(200, 600))
times, codes, stop = [], collections.Counter(), time.monotonic() + seconds


def work():
    from client import Client
    client = Client(student.token, student.user)
    while time.monotonic() < stop:
        started = time.monotonic()
        random.choice(actions)(client)
        times.append(time.monotonic() - started)
        codes[client.status] += 1
        time.sleep(0.05)


threads = [threading.Thread(target=work) for _ in range(workers)]
[t.start() for t in threads]
[t.join() for t in threads]
cuts = statistics.quantiles(times, n=100)
print(f"{len(times)} requests, {len(times) / seconds:.0f}/s, status {dict(codes)}")
print(f"p50 {cuts[49] * 1000:.0f} ms, p95 {cuts[94] * 1000:.0f} ms, p99 {cuts[98] * 1000:.0f} ms")
