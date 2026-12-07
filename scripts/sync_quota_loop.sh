#!/usr/bin/env bash
# 每 5 分钟在 Mac 上拉一次额度并推到设备（USB 连着时生效）
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
INTERVAL="${INTERVAL:-300}"
while true; do
  if /opt/homebrew/bin/adb get-state >/dev/null 2>&1; then
    python3 "$HERE/sync_quota.py" >/dev/null 2>&1 && echo "[$(date +%H:%M:%S)] quota synced"
  fi
  sleep "$INTERVAL"
done
