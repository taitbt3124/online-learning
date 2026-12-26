#!/usr/bin/env bash
set -euo pipefail
export IMAGE_PREFIX=${IMAGE_PREFIX:?Set IMAGE_PREFIX to registry/repository prefix}
export IMAGE_TAG=${1:?Usage: deploy.sh TAG [PREVIOUS_TAG]}
previous=${2:-}
docker compose pull user course enrollment progress assessment notification
if docker compose up -d --no-build --wait && python3 scripts/smoke.py; then
  exit 0
fi
if [[ -n "$previous" ]]; then
  export IMAGE_TAG="$previous"
  docker compose pull user course enrollment progress assessment notification
  docker compose up -d --no-build --wait
  python3 scripts/smoke.py
fi
exit 1
