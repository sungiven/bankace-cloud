#!/usr/bin/env bash
# 按 logs/*.pid 停止 run-local.sh 启动的服务（gateway / service-iam / service-treasury / service-compliance）。不动 infra（infra 用 docker compose -f infra/docker-compose.yml down）。
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
shopt -s nullglob
pids=("$ROOT"/logs/*.pid)
if (( ${#pids[@]} == 0 )); then
  echo "logs/ 下没有 PID 文件，无服务可停"
  exit 0
fi
for f in "${pids[@]}"; do
  name="$(basename "$f" .pid)"
  pid="$(cat "$f")"
  if kill -0 "$pid" 2>/dev/null; then
    kill "$pid"
    for _ in $(seq 1 30); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 1
    done
    if kill -0 "$pid" 2>/dev/null; then kill -9 "$pid"; fi
    echo "已停止 $name（pid $pid）"
  else
    echo "$name（pid $pid）未在运行"
  fi
  rm -f "$f"
done
