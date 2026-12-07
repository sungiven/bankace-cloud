# BankAce Cloud

BankAce 银行智能应用平台的 **Spring Cloud 微服务实现**（Java 21 / Spring Boot 3 / Spring Cloud）。

> 独立项目，与原型仓库 `aifm-ifrs`（Python + SvelteKit）解耦，仅复用其设计文档作为需求输入。

## 目录
- `docs/` — 架构设计、功能与业务逻辑详解、微服务架构 PPT、RFP 逐条对照表（需求与架构依据）
- `CLAUDE.md` — 项目级开发约定（技术栈、端口、构建、工程骨架）
- `KICKOFF.md` — 新会话起手说明与第一条消息模板

## 模块结构（四层骨架）
每个业务服务拆成四层 Maven 模块（依赖方向 domain ← application ← infra ← infra-kafka），启动模块集中在 `apps/`：
- `iam/iam-{domain,application,infra}`、`treasury/treasury-{domain,application,infra,infra-kafka}`、`compliance/compliance-{domain,application,infra,infra-kafka}`；
  包名 `com.bankace.<svc>.{domain,application,infra}`（Kafka 适配 `infra.kafka`）。当前代码整体先放 `*-infra`，domain / application 为空壳，后续任务逐步迁入。
- `apps/app-{iam,treasury,compliance}`：Spring Boot 启动模块（主类 `com.bankace.<svc>.<Svc>Application`、`application.yml`、Nacos 依赖）；
  jar 为 `apps/app-<svc>/target/app-<svc>-0.1.0-SNAPSHOT.jar`，`spring.application.name` 仍为 `service-<svc>`。
- 共享：`common-core`、`common-kafka`、`treasury-events`；入口 `gateway`；端到端 `e2e-tests`。

## 快速开始
落地从最小闭环起步：`infra + common-core + gateway + service-iam + service-treasury`（新会话起手见 `KICKOFF.md`），
随后接入 `service-compliance`（合规交易监控：订阅成交事件、规则评估、预警处置）。

前置：Java 21（`.sdkmanrc` = `21.0.13.1.2-amzn`，`sdk env`）、Docker（含 compose v2）、`curl`、`openssl`。
当前 shell 不在 docker 组时，所有 docker 命令及需要 Testcontainers 的 `./mvnw` 命令都包一层 `sg docker -c '…'`。

### 一键启动（推荐）
```bash
sg docker -c 'bash scripts/run-local.sh'   # 幂等：已 UP 的服务会跳过
bash scripts/stop-local.sh                 # 按 logs/*.pid 停止各服务（infra 保持运行）
sg docker -c 'docker compose -f infra/docker-compose.yml down'   # 停 infra（加 -v 会清空数据卷）
```
`run-local.sh` 依次：起 infra（`--wait`）→ `infra/postgres/ensure-databases.sh` 幂等补齐角色与库（已有数据卷时
init 脚本不会重跑，如 `compliance_db`）→ 生成 JWT 密钥（若无）→ 导入 Nacos 配置 →
`./mvnw -q -DskipTests package` → 在 `apps/` 目录下后台 `java -jar`（gateway 在其模块目录）启动
service-iam(8081) → service-treasury(8082) → service-compliance(8083) → gateway(8080)，逐个轮询 `/actuator/health` 至 UP。
已 UP 的服务会被跳过且不重新构建；改了代码要生效需先 `stop-local.sh` 再 `run-local.sh`。
日志 `logs/<服务>.log`、PID `logs/<服务>.pid`（`logs/` 已 gitignore）。

### 分步手动启动
```bash
sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait'   # 1. 起 infra
sg docker -c 'bash infra/postgres/ensure-databases.sh'                   #    补齐角色与库（幂等）
bash infra/keys/gen-jwt-keys.sh                                          # 2. 生成 JWT 密钥（infra/keys/dev/，gitignore）
bash infra/nacos/import-config.sh                                        # 3. 导入 Nacos 配置（namespace=dev, group=BANKACE）
./mvnw -q -DskipTests package                                            # 4. 构建
(cd apps && java -jar app-iam/target/app-iam-0.1.0-SNAPSHOT.jar)         # 5. 启动（各开一个终端；须在 apps/ 目录下，
(cd apps && java -jar app-treasury/target/app-treasury-0.1.0-SNAPSHOT.jar)  #    密钥路径 file:../infra/keys/dev 相对工作目录）
(cd apps && java -jar app-compliance/target/app-compliance-0.1.0-SNAPSHOT.jar)
(cd gateway && java -jar target/gateway-0.1.0-SNAPSHOT.jar)
```

### 地址与端口
| 组件 | 地址 |
|---|---|
| 网关（唯一对外入口） | http://localhost:8080 （`/api/iam/**` → service-iam，`/api/treasury/**` → service-treasury，`/api/compliance/**` → service-compliance） |
| service-iam / service-treasury / service-compliance | http://localhost:8081 / http://localhost:8082 / http://localhost:8083 |
| Nacos 控制台 | http://localhost:18080 |
| Kafka UI | http://localhost:8090 （topic `bankace.treasury.deal.v1`、死信 `bankace.treasury.deal.v1.compliance-monitor.DLT`） |
| PostgreSQL / Redis / Kafka | localhost:15432 / localhost:16379 / localhost:9092 |

### 手工体验（经网关）
```bash
TOKEN=$(curl -s localhost:8080/api/iam/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"chenming","password":"Bankace@2026"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
curl -s localhost:8080/api/treasury/limits -H "Authorization: Bearer $TOKEN"
```
询价 `POST /api/treasury/quotes` → 提交 `POST /api/treasury/deals`（经办）→ 复核 `POST /api/treasury/deals/{dealNo}/approve`（另一用户）；
查询 `deals`、`journal-entries?dealNo=`、`positions`、`nostro`、`limits`、`mt-messages?dealNo=`、`contracts`。

### 合规监控（经网关，合规专员 zhaomin）
service-compliance 以消费组 `compliance-monitor` 订阅 `bankace.treasury.deal.v1` 的 `DealBooked`，按 USD 等值、
对手（主体）与交易日评估规则：R-LARGE 大额（≥ 1,000,000）、R-STRUCT 可疑结构化拆分、R-FREQ 短时高频（生成告警），
R-ROUND 整数金额（仅记录）。告警状态 `OPEN → IN_PROGRESS → CLOSED / ESCALATED`。
```bash
CTOKEN=$(curl -s localhost:8080/api/iam/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"zhaomin","password":"Bankace@2026"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
H="Authorization: Bearer $CTOKEN"
# 查告警（过滤参数均可选：status / rule / subject / sourceRef，分页 page / size）
curl -s "localhost:8080/api/compliance/alerts?status=OPEN&rule=R-LARGE&subject=CITI_FX" -H "$H"
curl -s "localhost:8080/api/compliance/alerts?sourceRef=FX-2026-1" -H "$H"         # 按成交号定位
curl -s localhost:8080/api/compliance/alerts/ALT-2026-1 -H "$H"                     # 详情：流水 txns + 动作轨迹 actions
curl -s "localhost:8080/api/compliance/monitored-transactions?sourceRef=FX-2026-1" -H "$H"   # 流水及命中规则 hits
# 受理（OPERATE）→ 关闭（APPROVE；disposition ∈ FALSE_POSITIVE / NO_FURTHER_ACTION / EXPLAINED）
curl -s -X POST localhost:8080/api/compliance/alerts/ALT-2026-1/accept -H "$H"
curl -s -X POST localhost:8080/api/compliance/alerts/ALT-2026-1/close -H "$H" -H 'Content-Type: application/json' \
  -d '{"disposition":"FALSE_POSITIVE","comment":"正常客盘交易"}'
```
另有 `POST /alerts/{alertNo}/notes`、`POST /alerts/{alertNo}/escalate`（`{comment}`）与规则配置
`GET /rules`（含 `version`）、`PUT /rules/{code}`（APPROVE；`{enabled, params, version?}`，带 `version` 且与当前不一致返回
409 `CMP-4092`「规则已被他人修改」；参数越界返回 400 `CMP-4001`）、`GET /rules/{code}/changes`（VIEW；变更历史，最新在前，
含变更前后的开关/参数与操作人）。无 COMPLIANCE 权限的用户（如 chenming）访问返回 403。

**死信与排查**：业务 / 数据类消费失败按指数退避重试（1s 起 ×2，单次封顶 10s，累计约 60s），仍失败或属不可重试错误（信封非法、
反序列化失败等）时转入死信主题 `bankace.treasury.deal.v1.compliance-monitor.DLT`，并在 `logs/service-compliance.log`
记录 `event sent to DLT …`（含原分区 / 偏移）。排查：
```bash
grep -n "DLT" logs/service-compliance.log
sg docker -c 'docker compose -f infra/docker-compose.yml exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic bankace.treasury.deal.v1.compliance-monitor.DLT --from-beginning \
  --property print.key=true --property print.headers=true --timeout-ms 5000'
sg docker -c 'docker compose -f infra/docker-compose.yml exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --describe --group compliance-monitor'   # 消费进度 / 积压
```
死信头含异常类型与信息（`kafka_dlt-exception-*`）。修复原因后可把死信记录重新投递到源主题；消费按 `eventId` 幂等、且同一成交号只登记一次，重复投递不会重复生成流水或告警。
首次启动时消费组从最早偏移（`earliest`）回放主题中的全部历史 `DealBooked`。
**基础设施故障不进死信**：数据库 / 事务 / 连接类异常（连不上库、建不了事务、`TransientDataAccessException`、Redis 断连等）
无限重试（单次间隔封顶 60s，`bankace.consumer.infra-backoff.max-interval`），日志 `infra failure, will retry without DLT …`；
此时分区停在该消息上，**消费积压（上面 `--describe` 的 LAG）即告警信号**，恢复后自动继续。

### 新增事件消费者清单
在新服务里消费领域事件时按下面逐项落实（`common-kafka` 的 `KafkaConsumerAutoConfiguration` 只提供错误处理与 traceId，其余靠约定）：
1. **开启消费侧配置**：`bankace.consumer.enabled=true`（同时需要 spring-kafka 与 `KafkaTemplate` bean，死信经它发送）。
2. **注册载荷类型**：`new EnvelopeReader(Map.of(<eventType>, <Payload>.class, …))`；未注册的 eventType 读出为空，直接确认跳过。
   载荷非法时抛 `InvalidEventException` → 不重试直接进死信。
3. **幂等**：在 `@Transactional` 方法内调用 `IdempotentHandler.handleOnce(<consumer>, eventId, …)`，使「登记已处理」与业务写入同事务；
   模块 schema 里需有 `processed_event` 表：该模块的 `bankace.flyway.modules[*].locations` 加上 `classpath:db/common/processed`（common-core 自带建表脚本），并在 `bankace.idempotency.schemas` 登记「消费者名 → schema」（未登记的消费者调用即抛 `IllegalStateException`）。
4. **预建死信主题**：broker 关闭了自动建 topic，必须在 `infra/docker-compose.yml` 的 `kafka-init` 中加
   `<源主题>.<groupId>.DLT`（分区数可少于源主题），否则投死信会卡住该分区。
5. **只用 String 反序列化**（key / value 均为 `StringDeserializer`）：死信经 Boot 默认的 String `KafkaTemplate` 发送；
   若改用 `ErrorHandlingDeserializer` 等，失败记录的值是 `byte[]`，需自行提供 ByteArray 序列化的模板给 `DeadLetterPublishingRecoverer`。
6. **不要自定义容器工厂 / 多个 RecordInterceptor**：自动配置依赖 Boot 把唯一的 `CommonErrorHandler`、`RecordInterceptor`
   挂到默认 `kafkaListenerContainerFactory`；自定义工厂或容器中存在多个拦截器时默认的重试/死信与 traceId 会被**静默绕过**，需手动挂上。
7. **知晓重试语义**：业务异常有界重试后进死信；基础设施异常无限重试、永不进死信——用消费积压监控来发现，而不是死信。

## 测试
```bash
sg docker -c './mvnw -q verify'                              # 全量单元 + 集成测试（Testcontainers，不依赖运行中的栈）
sg docker -c 'bash scripts/reset-treasury-data.sh'           # 端到端前恢复 treasury 可变种子数据
sg docker -c './mvnw -q -Pe2e -pl e2e-tests -am test'        # 端到端验收（需全栈已启动，含 service-compliance）
```
`e2e-tests` 模块只在 profile `e2e` 中启用，不参与默认构建。`FxCase1E2ETest` 只经网关 `http://localhost:8080`：
chenming 询价/提交 FX 案例 1（EUR/USD 买 1,000,000 EUR、2 pips、Citi FX、合同 SVC-2026-331）→ liuyang 批准 →
校验 5 行分录、限额/头寸/Nostro/合同的**增量**、MT300 报文、Kafka `DealBooked` 事件；
随后验合规链路：30s 内出现该成交（`sourceRef=dealNo`）的 OPEN R-LARGE 告警（CITI_FX、USD 等值 1,085,000），
流水命中 R-LARGE 与 R-ROUND，zhaomin 受理并以 FALSE_POSITIVE 关闭，chenming 访问合规接口 403；最后登出后令牌失效（401）。

**可重复运行**：合同 SVC-2026-331 容量仅 2,000,000 USD，连续第二次记账会被 `CONTRACT_REQUIRED` 拦截。
`scripts/reset-treasury-data.sh` 把开发库中限额已用额、对手余额、Nostro、合同已用额恢复为种子值并清空头寸表
（不删除成交、分录、报文等历史），每次跑 e2e 前执行一次即可。

## 架构概览
微服务按限界上下文拆分、DB-per-service、Kafka 事件驱动；成交联动用 Saga + Outbox，核心强一致链内部保持同事务。详见 `docs/架构设计.md`。

## 开发账号
| 账号 | 角色 | 说明 |
|---|---|---|
| chenming | TRADER | 经办：询价、提交成交 |
| liuyang | RISK_MANAGER | 复核：批准 / 驳回成交（不能复核自己提交的成交） |
| zhaomin | COMPLIANCE_OFFICER | 合规专员（COMPLIANCE=APPROVE）：查询、受理、关闭 / 升级告警，修改监控规则 |
| demo_biz | SYS_ADMIN | 演示用户 |

密码均为 `Bankace@2026`。

service-iam 种子用户（chenming / liuyang / lina / zhaomin / demo_biz；zhouli 为停用账号）的初始密码由
`infra/nacos/config/service-iam.yaml` 的 `bankace.iam.initial-password` 注入（开发值 `Bankace@2026`），
种子迁移中只存空哈希，由 `DevPasswordInitializer` 在启动时写入 BCrypt 哈希；该初始化器须显式开启
`bankace.iam.dev-password-init.enabled=true`（默认关闭，开发 Nacos 配置已开启，生产不得开启）。
