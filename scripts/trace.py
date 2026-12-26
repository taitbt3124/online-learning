"""Shows every log line of one request across the services: python3 scripts/trace.py [CORRELATION_ID].

Without an ID it enrolls a new student first and traces that request. Needs the "logs" profile.
"""
import json
import subprocess
import sys
import time

from client import COURSE, new_user


def search(correlation):
    query = {"size": 200, "sort": ["@timestamp"], "query": {"term": {"correlationId": correlation}},
             "_source": False, "fields": ["@timestamp", "service.name", "log.level", "message"]}
    out = subprocess.run(["docker", "compose", "exec", "-T", "elasticsearch", "curl", "-fsS", "-H", "content-type: application/json",
                          "http://127.0.0.1:9200/learning-logs-*/_search", "-d", json.dumps(query)], capture_output=True, text=True, check=True)
    return [{name: values[0] for name, values in hit["fields"].items()} for hit in json.loads(out.stdout)["hits"]["hits"]]


expected = set()
if len(sys.argv) > 1:
    correlation = sys.argv[1]
else:
    student = new_user(name="Truy vết")
    student.post("enrollments", {"courseId": COURSE}, expect=201)
    correlation = student.correlation
    expected = {"gateway", "enrollment-service", "course-service", "notification-service"}
print("Correlation ID:", correlation)
for _ in range(20):
    rows = search(correlation)
    if rows and expected <= {r.get("service.name") for r in rows}:
        break
    time.sleep(2)
for row in rows:
    print(row["@timestamp"], f"{row.get('service.name', '?'):22}", f"{row.get('log.level', '?'):5}", row.get("message", "")[:140])
missing = expected - {r.get("service.name") for r in rows}
sys.exit(f"Missing logs from {sorted(missing)}" if missing or not rows else 0)
