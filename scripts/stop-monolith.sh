#!/usr/bin/env bash
# 按 logs/bankace-monolith.pid 停止 run-monolith.sh 启动的单体。不动 infra（postgres / redis 保持运行）。
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NAME=bankace-monolith
f="$ROOT/logs/$NAME.pid"
if [[ ! -f "$f" ]]; then
  echo "logs/$NAME.pid 不存在，单体未由 run-monolith.sh 启动或已停止"
  exit 0
fi
pid="$(cat "$f")"
if kill -0 "$pid" 2>/dev/null; then
  kill "$pid"
  for _ in $(seq 1 30); do
    kill -0 "$pid" 2>/dev/null || break
    sleep 1
  done
  if kill -0 "$pid" 2>/dev/null; then kill -9 "$pid"; fi
  echo "已停止 $NAME（pid $pid）"
else
  echo "$NAME（pid $pid）未在运行"
fi
rm -f "$f"
