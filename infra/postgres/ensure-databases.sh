#!/usr/bin/env bash
# 幂等创建缺失的角色与库（init 脚本只在空数据卷首次初始化时执行，已有数据卷的开发环境用本脚本补齐）。
set -euo pipefail
cd "$(dirname "$0")/.."
PSQL=(docker compose -f docker-compose.yml exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 -tA)

# iam / treasury / compliance：微服务形态各自一库；bankace：单体形态单库（bankace_db，三个业务 schema + platform）
for svc in iam treasury compliance bankace; do
  if [[ "$("${PSQL[@]}" -c "SELECT 1 FROM pg_roles WHERE rolname='$svc'")" != "1" ]]; then
    "${PSQL[@]}" -c "CREATE ROLE $svc LOGIN PASSWORD '$svc'"
    echo "已创建角色 $svc"
  fi
  if [[ "$("${PSQL[@]}" -c "SELECT 1 FROM pg_database WHERE datname='${svc}_db'")" != "1" ]]; then
    "${PSQL[@]}" -c "CREATE DATABASE ${svc}_db OWNER $svc"
    "${PSQL[@]}" -c "REVOKE ALL ON DATABASE ${svc}_db FROM PUBLIC"
    echo "已创建库 ${svc}_db"
  fi
done
echo "数据库就绪"
