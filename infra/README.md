# infra —— 本地开发基础设施

```bash
sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait'   # 起全部（微服务形态）
sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait postgres redis'   # 单体形态只需这两个
bash infra/nacos/import-config.sh                                        # 导入 Nacos 配置（namespace=dev, group=BANKACE）
bash infra/keys/gen-jwt-keys.sh                                          # 生成 JWT 密钥（infra/keys/dev/，已 gitignore）
```

| 服务 | 宿主端口 | 说明 |
|---|---|---|
| postgres | 15432 | 超级用户 postgres/postgres；`iam_db`(iam/iam)、`treasury_db`(treasury/treasury)、`compliance_db`(compliance/compliance)，单体 `bankace_db`(bankace/bankace，schema iam/treasury/compliance/platform)；均 `REVOKE ALL ... FROM PUBLIC`；已有数据卷时用 `bash infra/postgres/ensure-databases.sh` 幂等补建 |
| redis | 16379 | |
| nacos | 8848 / 9848 | 控制台 http://localhost:18080 |
| kafka | 9092 | KRaft 单节点，关闭自动建 topic；`kafka-init` 幂等建 `bankace.treasury.deal.v1` 与死信主题 `bankace.treasury.deal.v1.compliance-monitor.DLT`（各 3 分区） |
| kafka-ui | 8090 | kafbat/kafka-ui（固定 `v1.5.1`，不用 `latest`） |

单体形态（`scripts/run-monolith.sh`）只用 postgres 与 redis，不连 Nacos / Kafka。
重建开发库（破坏性）：`sg docker -c 'bash scripts/reset-dev-databases.sh --yes'`（不带 `--yes` 只列出将删除的库；目标库仍有连接时拒绝，需 `--force`；compose 项目被所有 worktree 共用）。

宿主机已占用 5432/6379，故 PG/Redis 映射到 15432/16379。

**所有端口只绑定 `127.0.0.1`**：开发栈全部是弱口令/免鉴权（postgres/postgres、Redis 无密码、Nacos Admin 免登录、
Kafka PLAINTEXT、kafka-ui 无登录），不得暴露到局域网。需要从其它机器访问时请走 SSH 隧道，不要改回 `0.0.0.0`。
镜像版本均固定；升级 kafka-ui 时改 compose 中的 tag 并 `docker compose -f infra/docker-compose.yml up -d --wait`。

## Kafka 数据卷
* Kafka 数据落在命名卷 `kafka-data`（`KAFKA_LOG_DIRS=/var/lib/kafka/data`），容器重建不丢 topic / offset。
  旧版本未设 `log.dirs`，数据在容器内 `/tmp/kafka-logs`，重建即丢。
* **从旧版切到命名卷需要重建一次 kafka 容器，此次 topic 数据（含消费位点、死信）会清空**：
  `sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait --force-recreate kafka kafka-init'`
  （kafka-init 会重新建 topic；之后可用 `bash scripts/reset-treasury-data.sh` 让下游数据与 Kafka 对齐）。
* `scripts/run-local.sh` 用 `up -d --wait --no-recreate`：只补起缺失/已停止的容器，**不会**因 compose 变更静默重建容器；
  compose 有改动需生效时手动执行上面的 `up`（可指定服务名）。
* `kafka-init` 脚本 `set -e`：任一建 topic 失败即非零退出，`--wait` 会报错而不是带着缺失的死信主题继续。

## Nacos 3 说明
* 必需环境变量：`NACOS_AUTH_TOKEN`（base64，>=32 字节）、`NACOS_AUTH_IDENTITY_KEY/VALUE`。
* `NACOS_AUTH_ENABLE=false`：SDK/gRPC 客户端无需鉴权。
* `NACOS_AUTH_ADMIN_ENABLE=false`：**仅开发**。Nacos 3 的 `/nacos/v3/admin/*` 默认要求登录（401），关闭后 import-config.sh 与验证 curl 可免登录。
* Admin API：`POST /nacos/v3/admin/core/namespace`（建命名空间）、`POST /nacos/v3/admin/cs/config`（发布配置，参数 `namespaceId/groupName/dataId/type/content`）、`GET /nacos/v3/admin/cs/config`（读取）。
* 配置文件中 `file:../infra/keys/dev/...` 相对进程工作目录：启动脚本在 `apps/` 下运行 `app-*` 与单体的 jar、在 `gateway/` 下运行网关，
  `../infra` 均解析到仓库根的 `infra/`。
