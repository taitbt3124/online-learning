#!/usr/bin/env bash
# Deploys one image tag, runs the smoke test and returns to the previous release when anything fails.
#
#   IMAGE_PREFIX=ghcr.io/owner/online-learning bash scripts/deploy.sh TAG
#
# Layout: DEPLOY_ROOT/releases/TAG holds the files of each release, DEPLOY_ROOT/shared/.env the settings and
# DEPLOY_ROOT/current and previous the tags. The Compose project has its own name, volumes and ports,
# so it can share a host with a development stack.
set -euo pipefail
# Real path: called through the "live" link, the root would be one folder too high.
release=$(cd "$(dirname "$0")/.." && pwd -P)
tag=${1:?Usage: deploy.sh TAG}
[[ "$tag" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]] || { echo "Invalid tag" >&2; exit 2; }
root=${DEPLOY_ROOT:-$(dirname "$(dirname "$release")")}
export IMAGE_PREFIX=${IMAGE_PREFIX:?Set IMAGE_PREFIX, for example ghcr.io/owner/online-learning}
export COMPOSE_PROJECT_NAME=${COMPOSE_PROJECT_NAME:-online-learning-prod}
fault=${DEMO_FAULT:-}
# A normal start takes under a minute; the demo fault does not need the full waiting time.
wait=${WAIT_TIMEOUT:-$([[ -n "$fault" ]] && echo 120 || echo 240)}
services=(user course enrollment progress assessment notification)
log() { echo "[$(date -u +%FT%TZ)] $*" | tee -a "$root/history.log"; }

mkdir -p "$root/shared"
exec 9>"$root/lock"
flock -n 9 || { echo "Another deployment is running" >&2; exit 1; }

bash "$release/scripts/init-env.sh" "$root/shared/.env" WEB_PORT=9088 GRAFANA_PORT=9300 PROMETHEUS_PORT=9390 \
  KIBANA_PORT=9561 RABBIT_UI_PORT=9672
current=$(cat "$root/current" 2>/dev/null || true)

# start TAG FAULT: runs the files and images of a release and tests it.
start() {
  local dir="$root/releases/$1"
  ln -sfn "$root/shared/.env" "$dir/.env"
  # Compose sees one fixed path, so a new release does not recreate PostgreSQL and RabbitMQ.
  ln -sfn "releases/$1" "$root/live"
  cd "$root/live" || return 1
  export IMAGE_TAG=$1 DEMO_FAULT=$2
  docker compose up -d --no-build --remove-orphans --wait --wait-timeout "$wait" || return 1
  # Mounted files change without a container change, so Nginx and Prometheus are told to read them again.
  docker compose up -d --no-build --no-deps --force-recreate --wait --wait-timeout 120 gateway prometheus grafana || return 1
  python3 scripts/smoke.py
}

pull() {
  local service image
  for service in "${services[@]}"; do
    image="$IMAGE_PREFIX-$service:$tag"
    docker image inspect "$image" >/dev/null 2>&1 || docker pull -q "$image" || return 1
  done
}

if [[ -n ${GHCR_USER:-} ]]; then
  # The workflow token arrives on stdin, is kept outside the user's own Docker login and removed at once.
  DOCKER_CONFIG=$(mktemp -d); export DOCKER_CONFIG
  trap 'rm -rf "$DOCKER_CONFIG"' EXIT
  docker login ghcr.io -u "$GHCR_USER" --password-stdin >/dev/null
fi
log "deploy $tag (current: ${current:-none}${fault:+, demo fault: $fault})"
pull || { log "FAILED $tag: cannot pull images, the running release was not touched"; exit 1; }

if start "$tag" "$fault"; then
  if [[ "$tag" != "$current" ]]; then
    [[ -z "$current" ]] || echo "$current" > "$root/previous"
    echo "$tag" > "$root/current"
  fi
  log "OK $tag"
  exit 0
fi

log "FAILED $tag: health check or smoke test"
docker compose ps -a || true
docker compose logs --tail 20 --no-color "${services[@]}" gateway || true
if [[ -z "$current" ]]; then log "No earlier release to return to"; exit 1; fi
if start "$current" ""; then log "ROLLED BACK to $current"; else log "ROLLBACK to $current FAILED, manual action needed"; fi
exit 1
