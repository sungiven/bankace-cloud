#!/usr/bin/env bash
# 一键起单体形态（幂等）：infra 只起 postgres、redis（--wait）→ 补齐数据库（bankace_db）→ JWT 密钥(若无)
# → 构建单体 jar（-Pmonolith）→ 在 apps/ 下后台启动 bankace-monolith(8080) → 轮询 /actuator/health 至 UP。
# 单体不连 Nacos / Kafka，配置全在 apps/bankace-monolith 的 application.yml；对外路径与经网关时相同（/api/<svc>/**）。
# 单体与网关同用 8080：微服务栈在运行时先 `bash scripts/stop-local.sh`。
# 日志 logs/bankace-monolith.log，PID logs/bankace-monolith.pid；停止用 scripts/stop-monolith.sh。
# 需要 docker 权限：当前 shell 不在 docker 组时用 `sg docker -c 'bash scripts/run-monolith.sh'`。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
LOGS="$ROOT/logs"
mkdir -p "$LOGS"
NAME=bankace-monolith
PORT=8080

# 公共函数：JDK 21 检查（ensure_jdk21）、health_up、port_busy、pid_alive
source "$ROOT/scripts/lib/common.sh"
ensure_jdk21

# 形态互斥：run-local.sh 起的微服务（任一 logs/<svc>.pid 存活）在跑时拒绝启动，避免两种形态混跑
for svc in gateway service-iam service-treasury service-compliance; do
  if pid_alive "$svc"; then
    echo "微服务形态正在运行（logs/$svc.pid），请先 bash scripts/stop-local.sh" >&2
    exit 1
  fi
done

# 8080 检查放在最前：已在运行的单体直接返回；被网关（或其它进程）占用时提示先停微服务栈
if port_busy "$PORT"; then
  if pid_alive "$NAME" && health_up "$PORT"; then
    echo "==> $NAME 已在 :$PORT 运行（health UP），跳过：http://localhost:$PORT"
    exit 0
  fi
  if pid_alive gateway; then
    echo "端口 $PORT 被微服务形态的网关占用（单体与网关同用 $PORT）：请先执行 bash scripts/stop-local.sh" >&2
  else
    echo "端口 $PORT 已被占用（单体需要该端口；若是 run-local.sh 起的网关请先 bash scripts/stop-local.sh）：" >&2
    ss -ltnp "sport = :$PORT" >&2 || true
  fi
  exit 1
fi

echo "==> [1/4] 启动 infra（只起 postgres、redis；docker compose --wait）"
# --no-recreate：只补起缺失/已停止的容器，不因 compose 变更静默重建（见 infra/README）
docker compose -f infra/docker-compose.yml up -d --wait --no-recreate postgres redis
# 已有数据卷时 init 脚本不会再执行：幂等补齐角色与库（单体用 bankace_db）
bash infra/postgres/ensure-databases.sh

echo "==> [2/4] 生成 JWT 密钥（已存在则跳过）"
bash infra/keys/gen-jwt-keys.sh

echo "==> [3/4] 构建单体 jar（./mvnw -q -Pmonolith -DskipTests package）"
./mvnw -q -Pmonolith -DskipTests package

echo "==> [4/4] 后台启动 $NAME"
# 工作目录 apps/：application.yml 中 file:../infra/keys/dev/... 解析到仓库根的 infra/（与 run-local.sh 的 app-* 相同）
cd "$ROOT/apps"
nohup java -jar "$NAME/target/$NAME-0.1.0-SNAPSHOT.jar" >"$LOGS/$NAME.log" 2>&1 </dev/null &
pid=$!
cd "$ROOT"
echo "$pid" >"$LOGS/$NAME.pid"
echo "    $NAME 启动中（pid $pid，日志 logs/$NAME.log）"
for _ in $(seq 1 90); do
  if health_up "$PORT"; then break; fi
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "$NAME 进程已退出，logs/$NAME.log 末尾：" >&2
    tail -n 40 "$LOGS/$NAME.log" >&2
    exit 1
  fi
  sleep 2
done
if ! health_up "$PORT"; then
  echo "$NAME 180s 内未 UP，见 logs/$NAME.log" >&2
  exit 1
fi
echo "==> $NAME UP：http://localhost:$PORT（/api/iam/**、/api/treasury/**、/api/compliance/**）"
