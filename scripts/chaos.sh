#!/usr/bin/env bash
# Incident drill: stops Course Service, shows the 503 with its Correlation ID, waits for the alert, then recovers.
set -euo pipefail
cd "$(dirname "$0")/.."
port=$(grep -E '^PROMETHEUS_PORT=' .env | cut -d= -f2); port=${port:-9090}
say() { echo "[$(date +%T)] $*"; }
alert() { curl -fsS "http://127.0.0.1:$port/api/v1/alerts" | python3 -c '
import json, sys
found = [a for a in json.load(sys.stdin)["data"]["alerts"] if a["labels"]["alertname"] == "ServiceDown" and a["labels"]["instance"] == "course:8080"]
print(found[0]["state"] if found else "none")'; }
wait_alert() { for _ in $(seq 1 45); do [[ $(alert) == "$1" ]] && return 0; sleep 2; done; echo "Alert did not become $1" >&2; return 1; }
trap 'docker compose start course >/dev/null 2>&1' EXIT

say "Stopping course"
docker compose stop course >/dev/null 2>&1
PYTHONPATH=scripts python3 - <<'PY'
import time
import uuid
from client import new_user
student = new_user(name="Diễn tập sự cố")
started = time.monotonic()
problem = student.post("enrollments", {"courseId": str(uuid.uuid4())}, expect=503)
print(f"  Enrollment answers 503 after {time.monotonic() - started:.1f}s: {problem['detail']} (correlation {student.correlation})")
print("  Other services keep working:", student.get("users/me")["role"], student.get("notifications/me")["total"], "notifications")
PY
docker compose logs --since 30s enrollment | grep -E 'Retrying|Giving up' | cut -c1-200 | tail -3
wait_alert firing
say "Alert ServiceDown is firing"
say "Starting course"
docker compose up -d --no-build --wait course >/dev/null 2>&1
wait_alert none
say "Alert resolved"
python3 scripts/smoke.py
