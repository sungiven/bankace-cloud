#!/usr/bin/env bash
# 删除并重建开发库 iam_db / treasury_db / compliance_db / bankace_db（库内全部数据丢失，含成交、分录、告警、审计等历史）。
# 重建后为空库：各服务（或单体）下次启动时由 Flyway 按模块 schema 重新迁移并写入种子数据。
# 仅用于开发 infra（infra/docker-compose.yml 的 postgres）；角色保留，库由 infra/postgres/ensure-databases.sh 重建。
# 破坏性操作：必须显式带 --yes，否则只打印将删除的库并退出。
# 建议先停服务（scripts/stop-local.sh / scripts/stop-monolith.sh）；仍有连接时用 DROP DATABASE ... WITH (FORCE) 断开。
# 需要 docker 权限：`sg docker -c 'bash scripts/reset-dev-databases.sh --yes'`。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DBS=(iam_db treasury_db compliance_db bankace_db)

echo "将删除并重建以下开发库（数据全部丢失）：${DBS[*]}"
if [[ "${1:-}" != "--yes" || $# -ne 1 ]]; then
  echo "未执行任何操作。确认后请带 --yes 重新运行：bash scripts/reset-dev-databases.sh --yes" >&2
  exit 1
fi

PSQL=(docker compose -f "$ROOT/infra/docker-compose.yml" exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 -q)
for db in "${DBS[@]}"; do
  "${PSQL[@]}" -c "DROP DATABASE IF EXISTS $db WITH (FORCE)"
  echo "已删除 $db"
done
# 幂等补齐角色与库（含 REVOKE ALL ... FROM PUBLIC）
bash "$ROOT/infra/postgres/ensure-databases.sh"
echo "开发库已重建为空库：${DBS[*]}（启动服务 / 单体时由 Flyway 迁移并写入种子）"
