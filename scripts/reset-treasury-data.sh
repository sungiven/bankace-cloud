#!/usr/bin/env bash
# 把开发库（微服务 treasury_db / 单体 bankace_db 的 treasury schema）中会被成交批准改动的可变种子行恢复为 V3 种子值，使 e2e 验收可重复运行：
# 限额额度/已用额、对手余额、Nostro 余额、合同 SVC-2026-331 已用额；清空头寸表。
# 不删除成交 / 分录 / 报文 / 审计 / 限额占用流水等历史数据（与 treasury-infra 测试中的 SeedReset 同一集合）。
# 用法：reset-treasury-data.sh [--db treasury_db|bankace_db]（默认 treasury_db；单体形态用 --db bankace_db）。
# 需要 docker 权限：`sg docker -c 'bash scripts/reset-treasury-data.sh [--db bankace_db]'`。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DB=treasury_db
while (( $# > 0 )); do
  case "$1" in
    --db) DB="${2:-}"; shift 2 || { echo "--db 需要参数" >&2; exit 2; } ;;
    --db=*) DB="${1#--db=}"; shift ;;
    -h|--help) sed -n '2,6p' "$0"; exit 0 ;;
    *) echo "未知参数：$1（用法：$0 [--db treasury_db|bankace_db]）" >&2; exit 2 ;;
  esac
done
case "$DB" in
  treasury_db) DB_USER=treasury ;;   # 微服务形态：service-treasury 自有库
  bankace_db)  DB_USER=bankace ;;    # 单体形态：单库，treasury schema
  *) echo "--db 只能是 treasury_db 或 bankace_db：$DB" >&2; exit 2 ;;
esac
docker compose -f "$ROOT/infra/docker-compose.yml" exec -T postgres \
  psql -q -v ON_ERROR_STOP=1 -U "$DB_USER" -d "$DB" <<'SQL'
BEGIN;
UPDATE treasury.limit_line SET limit_amount = s.l, used_amount = s.u FROM (VALUES
  ('GROUP','FX_ALL',30000000,9200000),('COUNTERPARTY','CITI_FX',8000000,2400000),
  ('COUNTERPARTY','JPM_LDN',6000000,5100000),('PRODUCT','SPOT',12000000,3200000),
  ('PRODUCT','FORWARD',10000000,4600000),('PRODUCT','SWAP',8000000,2100000),
  ('TENOR','FWD_1Y_PLUS',5000000,1200000)) s(lv, rk, l, u)
 WHERE limit_line.level = s.lv AND limit_line.ref_key = s.rk;
DELETE FROM treasury.counterparty_balance;
INSERT INTO treasury.counterparty_balance (counterparty_code, currency, balance) VALUES
  ('CITI_FX','USD',5000000),('CITI_FX','EUR',2000000),('JPM_LDN','USD',10000000),
  ('JPM_LDN','EUR',5000000),('JPM_LDN','GBP',3000000);
UPDATE treasury.nostro_account SET balance = s.b FROM (VALUES ('USD',50000000),('EUR',20000000),
  ('GBP',10000000),('CNY',50000000),('KZT',5000000000)) s(c, b) WHERE nostro_account.currency = s.c;
UPDATE treasury.purpose_contract SET used_usd = 0 WHERE contract_no = 'SVC-2026-331';
DELETE FROM treasury.position;
COMMIT;
SQL
echo "$DB（treasury schema）可变种子行已恢复为种子值"
