#!/usr/bin/env bash
# 删除并重建开发库 iam_db / treasury_db / compliance_db / bankace_db（库内全部数据丢失，含成交、分录、告警、审计等历史）。
# 重建后为空库：各服务（或单体）下次启动时由 Flyway 按模块 schema 重新迁移并写入种子数据。
# 仅用于开发 infra（infra/docker-compose.yml 的 postgres）；角色保留，库由 infra/postgres/ensure-databases.sh 重建。
# 注意：compose 项目名固定为 bankace-infra，**所有 worktree 共用同一个 postgres 容器与数据卷**——
# 在任一 worktree 里执行都会清掉其它 worktree / 会话正在用的开发库。
#
# 用法：reset-dev-databases.sh --yes [--force]
#   --yes   必需：确认删除；不带则只打印将删除的库并退出（exit 1）
#   --force 目标库仍有连接（服务 / 单体 / psql 会话未停）时仍执行，用 DROP DATABASE ... WITH (FORCE) 断开；
#           不带时发现连接即列出「库 + 连接数」并拒绝（exit 1）
# 需要 docker 权限：`sg docker -c 'bash scripts/reset-dev-databases.sh --yes'`。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DBS=(iam_db treasury_db compliance_db bankace_db)

echo "将删除并重建以下开发库（数据全部丢失）：${DBS[*]}"
yes=0; force=0
for a in "$@"; do
  case "$a" in
    --yes) yes=1 ;;
    --force) force=1 ;;
    *) echo "未知参数：$a（用法：$0 --yes [--force]）；未执行任何操作" >&2; exit 1 ;;
  esac
done
if (( yes == 0 )); then
  echo "未执行任何操作。确认后请带 --yes 重新运行：bash scripts/reset-dev-databases.sh --yes" >&2
  exit 1
fi

PSQL=(docker compose -f "$ROOT/infra/docker-compose.yml" exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 -q)
in_list="$(printf "'%s'," "${DBS[@]}")"; in_list="${in_list%,}"
# 目标库上的现有连接（排除本会话自身的 backend）
conns="$("${PSQL[@]}" -tA -F ' ' -c "SELECT datname, count(*) FROM pg_stat_activity
  WHERE datname IN ($in_list) AND pid <> pg_backend_pid() GROUP BY datname ORDER BY datname")"
if [[ -n "$conns" ]]; then
  echo "目标库仍有连接（库 连接数）：" >&2
  echo "$conns" | sed 's/^/  /' >&2
  if (( force == 0 )); then
    echo "拒绝执行：请先停服务（scripts/stop-local.sh / scripts/stop-monolith.sh）及其它会话；确需强制断开请加 --force" >&2
    exit 1
  fi
  echo "已指定 --force：将强制断开上述连接后删除"
fi

for db in "${DBS[@]}"; do
  "${PSQL[@]}" -c "DROP DATABASE IF EXISTS $db WITH (FORCE)"
  echo "已删除 $db"
done
# 幂等补齐角色与库（含 REVOKE ALL ... FROM PUBLIC）
bash "$ROOT/infra/postgres/ensure-databases.sh"
echo "开发库已重建为空库：${DBS[*]}（启动服务 / 单体时由 Flyway 迁移并写入种子）"
