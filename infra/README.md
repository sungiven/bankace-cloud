# infra —— 本地开发基础设施

```bash
sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait'   # 起全部
bash infra/nacos/import-config.sh                                        # 导入 Nacos 配置（namespace=dev, group=BANKACE）
bash infra/keys/gen-jwt-keys.sh                                          # 生成 JWT 密钥（infra/keys/dev/，已 gitignore）
```

| 服务 | 宿主端口 | 说明 |
|---|---|---|
| postgres | 15432 | 超级用户 postgres/postgres；`iam_db`(iam/iam)、`treasury_db`(treasury/treasury) |
| redis | 16379 | |
| nacos | 8848 / 9848 | 控制台 http://localhost:18080 |
| kafka | 9092 | KRaft 单节点，关闭自动建 topic；`kafka-init` 建 `bankace.treasury.deal.v1`（3 分区） |
| kafka-ui | 8090 | kafbat/kafka-ui |

宿主机已占用 5432/6379，故 PG/Redis 映射到 15432/16379。

## Nacos 3 说明
* 必需环境变量：`NACOS_AUTH_TOKEN`（base64，>=32 字节）、`NACOS_AUTH_IDENTITY_KEY/VALUE`。
* `NACOS_AUTH_ENABLE=false`：SDK/gRPC 客户端无需鉴权。
* `NACOS_AUTH_ADMIN_ENABLE=false`：**仅开发**。Nacos 3 的 `/nacos/v3/admin/*` 默认要求登录（401），关闭后 import-config.sh 与验证 curl 可免登录。
* Admin API：`POST /nacos/v3/admin/core/namespace`（建命名空间）、`POST /nacos/v3/admin/cs/config`（发布配置，参数 `namespaceId/groupName/dataId/type/content`）、`GET /nacos/v3/admin/cs/config`（读取）。
* 配置文件中 `file:../infra/keys/dev/...` 相对服务模块目录（`mvn` 在模块目录下运行）。
