#!/usr/bin/env bash
# 一键起本地全栈（幂等）：infra(--wait) → 补齐数据库 → JWT 密钥(若无) → 导入 Nacos 配置 → 构建 jar → 后台启动
# service-iam(8081) / service-treasury(8082) / service-compliance(8083) / gateway(8080) → 轮询 /actuator/health 至 UP。
# 已经 UP 的服务跳过启动。日志 logs/<svc>.log，PID logs/<svc>.pid；停止用 scripts/stop-local.sh。
# 需要 docker 权限：当前 shell 不在 docker 组时用 `sg docker -c 'bash scripts/run-local.sh'`。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
LOGS="$ROOT/logs"
mkdir -p "$LOGS"

# 公共函数：JDK 21 检查（ensure_jdk21）、health_up、port_busy、pid_alive
source "$ROOT/scripts/lib/common.sh"
ensure_jdk21

# 启动顺序（名称仍用 service-*，实际 jar 为 apps/app-*/target/app-*-0.1.0-SNAPSHOT.jar）：IAM 先起（网关与各服务校验令牌要拉 IAM 的 JWKS）；网关最后
SERVICES=(service-iam:8081 service-treasury:8082 service-compliance:8083 gateway:8080)

# 形态互斥（在起 infra 之前检查）：单体与网关同用 8080。单体在跑时 8080 的 health 也是 UP，
# 下面的循环会把它误当成网关而跳过、再起 app-*，造成两种形态混跑，故先拦下。
if pid_alive bankace-monolith; then
  echo "单体正在运行（logs/bankace-monolith.pid），请先 bash scripts/stop-monolith.sh" >&2
  exit 1
fi
if port_busy 8080 && ! pid_alive gateway; then
  echo "端口 8080 已被占用，但不是 run-local.sh 起的网关（可能是单体或手工启动的进程）：" >&2
  echo "  单体请先 bash scripts/stop-monolith.sh；手工启动的网关 / 其它进程请先停掉再运行本脚本" >&2
  ss -ltnp "sport = :8080" >&2 || true
  exit 1
fi

echo "==> [1/5] 启动 infra（docker compose --wait）"
# --no-recreate：只补起缺失/已停止的容器，不因 compose 变更静默重建（重建 kafka 会丢 topic 数据，见 infra/README）
docker compose -f infra/docker-compose.yml up -d --wait --no-recreate
# kafka-init 是一次性容器：--no-recreate 只会用旧命令重跑它。单独按当前 compose 重建（--no-deps 不碰 kafka 本身），
# 保证新增消费者在 kafka-init 里加的死信主题会被建出来；建 topic 用 --if-not-exists，幂等。
docker compose -f infra/docker-compose.yml up -d --wait --no-deps --force-recreate kafka-init
# 已有数据卷时 init 脚本不会再执行：幂等补齐新增服务的角色与库（如 compliance_db）
bash infra/postgres/ensure-databases.sh

echo "==> [2/5] 生成 JWT 密钥（已存在则跳过）"
bash infra/keys/gen-jwt-keys.sh

echo "==> [3/5] 导入 Nacos 配置"
bash infra/nacos/import-config.sh

todo=()
for s in "${SERVICES[@]}"; do
  name="${s%%:*}"; port="${s##*:}"
  if health_up "$port"; then
    echo "    $name 已在 :$port 运行（health UP），跳过"
  elif port_busy "$port"; then
    echo "端口 $port 已被占用但 health 非 UP（$name 期望使用该端口），请先释放：" >&2
    ss -ltnp "sport = :$port" >&2 || true
    exit 1
  else
    todo+=("$s")
  fi
done

if (( ${#todo[@]} == 0 )); then
  echo "==> 全部服务均已 UP：网关 http://localhost:8080"
  exit 0
fi

echo "==> [4/5] 构建 jar（./mvnw -q -Pmicroservices -DskipTests package）"
./mvnw -q -Pmicroservices -DskipTests package

echo "==> [5/5] 后台启动服务"
for s in "${todo[@]}"; do
  name="${s%%:*}"; port="${s##*:}"
  # 启动模块 apps/app-<svc>（service-* 的启动 jar）或 gateway；工作目录取其上一级（apps/ 或 gateway/ 的父目录之下一层），
  # 使 Nacos 配置中的 file:../infra/keys/dev/... 仍解析到仓库根的 infra/（apps/ 与 gateway/ 同为根下一级目录）
  # 简单命令直接后台化：$! 即 java 进程本身；标准流全部重定向，不占用调用方管道
  if [[ "$name" == service-* ]]; then
    workdir="$ROOT/apps"; jar="app-${name#service-}/target/app-${name#service-}-0.1.0-SNAPSHOT.jar"
  else
    workdir="$ROOT/$name"; jar="target/$name-0.1.0-SNAPSHOT.jar"
  fi
  cd "$workdir"
  nohup java -jar "$jar" >"$LOGS/$name.log" 2>&1 </dev/null &
  pid=$!
  cd "$ROOT"
  echo "$pid" >"$LOGS/$name.pid"
  echo "    $name 启动中（pid $pid，日志 logs/$name.log）"
  # 等本服务 UP 再起下一个（IAM 须先就绪）
  for _ in $(seq 1 90); do
    if health_up "$port"; then break; fi
    if ! kill -0 "$pid" 2>/dev/null; then
      echo "$name 进程已退出，logs/$name.log 末尾：" >&2
      tail -n 40 "$LOGS/$name.log" >&2
      exit 1
    fi
    sleep 2
  done
  if ! health_up "$port"; then
    echo "$name 180s 内未 UP，见 logs/$name.log" >&2
    exit 1
  fi
  echo "    $name UP（:$port）"
done

echo "==> 全部 UP：网关 http://localhost:8080 | Nacos 控制台 http://localhost:18080 | Kafka UI http://localhost:8090"
