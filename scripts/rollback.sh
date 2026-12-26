#!/usr/bin/env bash
set -euo pipefail
exec bash scripts/deploy.sh "${1:?Usage: rollback.sh PREVIOUS_TAG}"
