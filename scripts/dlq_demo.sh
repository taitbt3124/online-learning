#!/usr/bin/env bash
# Demonstrates consumer retry and dead-lettering: publishes a malformed event that only Notification
# consumes, waits for the 3 attempts (1s, 2s backoff) and shows it in notification.events.dlq.
# Uses the RabbitMQ management API published on localhost (RABBIT_UI_PORT).
set -euo pipefail
cd "$(dirname "$0")/.."
set -a
# shellcheck source=/dev/null
. ./.env
set +a
api="http://127.0.0.1:${RABBIT_UI_PORT:-15672}/api"
auth="${RABBIT_USER:-learning}:${RABBIT_PASSWORD:?}"
depth() { curl -fsS -u "$auth" "$api/queues/%2F/notification.events.dlq" | python3 -c 'import sys,json;print(json.load(sys.stdin)["messages"])'; }

before=$(depth)
echo "DLQ notification.events.dlq before: $before"
curl -fsS -u "$auth" -H 'content-type: application/json' -X POST "$api/exchanges/%2F/learning.events/publish" \
  -d '{"properties":{"content_type":"application/json"},"routing_key":"assessment.graded","payload":"{not json","payload_encoding":"string"}' >/dev/null
echo "Published malformed assessment.graded event, waiting for retries..."
for _ in $(seq 1 20); do
  sleep 1
  now=$(depth)
  if (( now > before )); then
    echo "DLQ notification.events.dlq after: $now (message dead-lettered after 3 attempts)"
    docker compose logs --since 30s notification 2>&1 | grep -E "Retry|DLQ|rejected|Execution of Rabbit message listener failed" | tail -3 || true
    echo "Inspect or move it back in the RabbitMQ UI: Queues > notification.events.dlq > Get messages / Move messages."
    exit 0
  fi
done
echo "Message did not reach the DLQ" >&2
exit 1
