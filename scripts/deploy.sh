#!/usr/bin/env bash
set -euo pipefail
image=${1:?Usage: bash scripts/deploy.sh IMAGE_TAG [PREVIOUS_IMAGE_TAG]}
previous=${2:-}
export LEARNING_IMAGE="$image"
docker compose pull user course enrollment progress assessment notification
if docker compose up -d --no-build --wait && python3 scripts/smoke.py; then
  exit 0
fi
if [[ -n "$previous" ]]; then
  export LEARNING_IMAGE="$previous"
  docker compose up -d --no-build --wait
  python3 scripts/smoke.py
fi
exit 1
