#!/usr/bin/env bash
# 将 infra/nacos/config/*.yaml 导入 Nacos（namespace=dev, group=BANKACE, type=yaml）。幂等。
# 使用 Nacos 3 Admin API（开发环境 compose 设置 NACOS_AUTH_ADMIN_ENABLE=false，免登录）。
set -euo pipefail
NACOS="${NACOS_ADDR:-http://localhost:8848}"
DIR="$(cd "$(dirname "$0")/config" && pwd)"

# 创建命名空间（已存在时忽略错误）
curl -s -X POST "$NACOS/nacos/v3/admin/core/namespace" \
  --data-urlencode "namespaceId=dev" \
  --data-urlencode "namespaceName=dev" \
  --data-urlencode "namespaceDesc=BankAce dev" >/dev/null || true

for f in "$DIR"/*.yaml; do
  id="$(basename "$f")"
  resp="$(curl -s -X POST "$NACOS/nacos/v3/admin/cs/config" \
    --data-urlencode "namespaceId=dev" \
    --data-urlencode "groupName=BANKACE" \
    --data-urlencode "dataId=$id" \
    --data-urlencode "type=yaml" \
    --data-urlencode "content@$f")"
  if [[ "$resp" != *'"code":0'* ]]; then echo "发布失败 $id: $resp" >&2; exit 1; fi
  echo "已发布 $id"
done
