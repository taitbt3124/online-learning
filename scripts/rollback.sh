#!/usr/bin/env bash
# Returns to the previous release, or to the given tag. Run it from any release folder on the server.
# Data is not rolled back: schema changes only add columns and tables, so older images keep working.
set -euo pipefail
# Real path: called through the "live" link, the root would be one folder too high.
release=$(cd "$(dirname "$0")/.." && pwd -P)
root=${DEPLOY_ROOT:-$(dirname "$(dirname "$release")")}
tag=${1:-$(cat "$root/previous" 2>/dev/null || true)}
[[ -n "$tag" && -d "$root/releases/$tag" ]] || { echo "No previous release found. Usage: rollback.sh TAG" >&2; exit 1; }
DEPLOY_ROOT="$root" exec bash "$root/releases/$tag/scripts/deploy.sh" "$tag"
