#!/usr/bin/env bash
# Creates .env from .env.example with random passwords. Never changes an existing .env.
# Usage: init-env.sh [FILE] [NAME=VALUE ...]   (extra settings replace the example's values)
set -euo pipefail
cd "$(dirname "$0")/.."
target=${1:-.env}
if [[ $# -gt 0 ]]; then shift; fi
if [[ -e "$target" ]]; then echo "$target exists, left unchanged"; exit 0; fi
umask 077
python3 -I - "$@" > "$target.tmp" <<'PY'
import re, secrets, sys
changes = dict(item.split("=", 1) for item in sys.argv[1:])
for line in open(".env.example", encoding="utf-8").read().splitlines():
    name, separator, value = line.partition("=")
    if separator and name in changes:
        line = f"{name}={changes.pop(name)}"
    elif separator and not name.startswith("#") and value.startswith("change-me"):
        line = f"{name}={secrets.token_urlsafe(24)}"
    print(line)
for name, value in changes.items():
    print(f"{name}={value}")
PY
mv "$target.tmp" "$target"
echo "Created $target with random passwords"
