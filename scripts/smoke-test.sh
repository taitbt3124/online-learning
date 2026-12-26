#!/usr/bin/env bash
set -euo pipefail
python3 scripts/smoke.py
python3 scripts/business_cases.py
