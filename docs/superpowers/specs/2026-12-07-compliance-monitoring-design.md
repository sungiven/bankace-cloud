# BankAce Cloud · 第二步：合规交易监控（service-compliance）设计文档

> 日期：2026-12-07 · 状态：待审批
> 前置：第一步最小闭环（`docs/superpowers/specs/2026-12-04-minimal-loop-design.md`，分支 `feature/minimal-loop`，未合并 main）
> 需求来源：`docs/架构设计.md`（合规 = 订阅各域交易事件做横切监控，最终一致）、《AIFC功能与业务逻辑详解》模块 4.3 交易监控 / 4.4 预警管理
> 本步分支：`feature/compliance-monitoring`（从 `feature/minimal-loop` 拉出）

---

## 1. 意图

新增第一个**事件消费者** `service-compliance`：订阅 Treasury 的成交事件，按可配置规则做**事后交易监控**，命中即生成告警，告警进入统一的**预警队列**，由合规专员按状态机处置并全程留痕。

衡量标准与第一步相同：**后续消费方（reporting、工作台、fatca）能照着这个模式建**。所以本步除了业务功能，还要沉淀两样正式组件：

1. **共享事件契约模块**：生产方与消费方共用的事件定义（现在 `DealBooked` 等只在 Treasury 内部）。
2. **消费侧模板**：信封反序列化、幂等、重试/死信、traceId 贯穿，放进 `common-core` 供后续服务复用。

要跑通的链路：

```
Treasury 批准 → Outbox → Kafka bankace.treasury.deal.v1 (DealBooked)
  → service-compliance 消费（幂等）→ 记入监控流水 → 逐条规则评估
  → 命中：规则命中记录；需预警的 → 新建或归并告警 → 预警队列
  → 合规专员：受理 → 调查（备注）→ 关闭 / 升级，每步留痕
```

## 2. 目标 / 非目标 / 反目标

### 目标
1. 抽出事件契约模块 `treasury-events`，Treasury 改为依赖它发事件；`DealBooked` 增加 `tradeDate` 字段（向后兼容的新增字段）。
2. `common-core` 增加消费侧组件：信封反序列化、`IdempotentHandler` 接入、重试 + 死信主题、Kafka 头 `traceId` → MDC。
3. `service-compliance`（8083）：消费 `DealBooked`，实现 4 条规则（R-LARGE / R-STRUCT / R-FREQ / R-ROUND），规则阈值与启停可配置。
4. 预警队列：告警状态机 OPEN → IN_PROGRESS → CLOSED / ESCALATED，处置动作全程审计。
5. 查询接口：告警列表/详情、监控流水、规则命中、规则配置；经网关 `/api/compliance/**` 访问，权限走 `COMPLIANCE` 模块。
6. 验收：e2e 在案例 1 成交批准后，经网关在合规告警里看到 R-LARGE 告警（含该 dealNo）；合规专员 zhaomin 走完 受理 → 关闭。

### 非目标（本步不做）
- 名单筛查（制裁/PEP）、KYC 与 UBO、客户画像比对、事后批量回溯（PE-xxx）、SAR/STR 与监管报表、MiFID II。
- R-XBORDER（需要国家风险数据）、R-DORMANT（文档中即为停用）。
- Treasury 成交流程中的同步合规检查（复核视图「筛查结论」仍为 `NOT_PERFORMED`）。
- 合规服务对外发事件（如 `AlertRaised` 给工作台）：等工作台服务时再加，本步 `bankace.outbox.enabled=false`。
- 规则变更后对历史流水的回溯重算。

### 反目标（能跑但算失败）
- 合规服务故障或积压**影响 Treasury 成交**（必须完全异步解耦）。
- 重复投递或重放导致**重复告警 / 重复计数**。
- 并发消费导致聚合类规则**漏报**（如 3 笔拆分分在不同分区同时到达，各自只数到 2 笔）。
- 规则阈值写死在代码里。
- 消费逻辑写成合规专用的一次性代码，后续服务无法复用。

## 3. 约束

- 沿用第一步的全部技术栈、版本、约定（Java 21、Spring Boot 3.5.16、Spring Cloud 2025.0.3、Nacos、JPA + Flyway、DB-per-service、错误体 `{code,message,details,traceId}`、RS256 验签 + 吊销检查）。
- 端口 8083；数据库 `compliance_db`，账号 `compliance/compliance`（infra 初始化脚本新增）。
- Kafka 主题沿用 `bankace.treasury.deal.v1`（3 分区，key = dealNo），消费组 `compliance-monitor`。
- 权限：`COMPLIANCE` 模块。种子里 `COMPLIANCE_OFFICER`（赵敏 zhaomin）= APPROVE，`SYS_ADMIN`（demo_biz）= ADMIN，其他角色无合规权限。

## 4. 方案取舍（已定：A）

| 方案 | 内容 | 取舍 |
|---|---|---|
| **A（选定）** | 只做交易监控 + 预警队列，纯异步消费 | 不改成交主链路；最符合架构文档"合规订阅事件做监控、最终一致" |
| B | A + 名单筛查同步嵌入成交提交 | Treasury 同步依赖合规，需熔断/降级策略，改动大，单独设计 |
| C | A + SAR/STR 报送 | 依赖告警流程稳定，放后续步 |

## 5. 设计

### 5.1 事件契约模块 `treasury-events`

- 新 Maven 模块，只含事件 payload record 与其枚举，无 Spring 依赖：`DealSubmitted`、`DealRejected`、`DealBooked`，以及 `DealEventTypes`（事件类型常量）、`TreasuryTopics`（主题名常量）。
- 事件中引用的方向枚举在契约模块内定义（如 `DealSide`）；Treasury 内部是否改用它由实施决定，但发出的 JSON 字段名与取值不变。
- `DealBooked` 新增 `tradeDate`（LocalDate，= 成交的业务日）。新增字段对已在 Kafka 中的旧消息：消费方遇到缺 `tradeDate` 的旧事件时用 `approvedAt` 换算日期兜底（时区 `Asia/Almaty`）。
- `EventJson` 开启 `USE_BIG_DECIMAL_FOR_FLOATS`，保证金额反序列化不丢精度（最终审查遗留项）。

### 5.2 消费侧组件（common-core）

- `EventEnvelope<T>` 反序列化：按信封 `eventType` 分派到 payload 类型；不认识的 `eventType` **跳过并确认**（同一主题上有 DealSubmitted / DealRejected，合规本步只处理 DealBooked）。
- 幂等：处理函数在一个本地事务内调用 `IdempotentHandler.handleOnce(consumer, eventId, ...)`，`consumer = "compliance-monitor"`；重复事件直接跳过。
- 错误处理：Spring Kafka `DefaultErrorHandler`，指数退避重试（实施可定次数，建议 1s 起、最多约 1 分钟内若干次），耗尽后转死信主题 `<原主题>.<consumer>.DLT`（即 `bankace.treasury.deal.v1.compliance-monitor.DLT`）。反序列化失败（毒消息）**不重试**直接进死信。
- **基础设施故障不进死信**（最终审查后补充，裁决 Y）：异常因果链上出现数据库连接 / 事务获取失败、`TransientDataAccessException`（含锁超时、乐观锁冲突）、Redis 连接失败、`ConnectException`、`SQLTransientException` 时，按指数退避**无限重试**（单次间隔上限 `bankace.consumer.infra-backoff.max-interval`，默认 60s），宁可阻塞分区也不丢合规覆盖；每次重试打 WARN，消费积压（lag）即告警信号。只有业务 / 数据异常走"有限重试后进死信"。
- traceId：消费前把 Kafka 头 `traceId`（或信封 traceId）放进 MDC `requestId`，处理完清除，使日志与网关请求串起来。
- 以上做成 `common-core` 的自动配置，按 `bankace.consumer.enabled` 开关，后续服务直接复用。

### 5.3 数据模型（compliance_db）

| 表 | 用途 | 要点 |
|---|---|---|
| `monitored_txn` | 监控流水：每笔被监控的成交一行 | `source_ref`（dealNo，唯一）、`source_type`（FX_DEAL）、`subject_code`（对手代码）、`trade_date`、`product`、`side`、`pair`、`notional`、`notional_ccy`、`usd_amount`、`value_date`、`event_id`、`received_at` |
| `monitoring_rule` | 规则配置 | `code`（主键）、`name`、`category`、`action`（ALERT / RECORD_ONLY）、`severity`、`enabled`、`params`（JSONB）、`updated_by`、`updated_at`、`@Version` |
| `monitoring_rule_change` | 规则变更历史（裁决 AA） | `rule_code`、`old_enabled`、`old_params`、`new_enabled`、`new_params`、`actor_id`、`actor_name`、`at`；每次 PUT 同事务写一行 |
| `rule_hit` | 规则命中记录（含仅记录类） | `txn_id`、`rule_code`、`hit_at`、`details`（JSONB，命中时的计算值与阈值快照）；唯一 `(txn_id, rule_code)` |
| `alert` | 告警 | `alert_no`（`ALT-{年}-{序号}`）、`rule_code`、`subject_code`、`severity`、`status`、`total_usd_amount`、`txn_count`、`assignee_id`、`assignee_name`、`disposition`、`created_at`、`updated_at`、`@Version` |
| `alert_txn` | 告警 ↔ 流水关联 | 唯一 `(alert_id, txn_id)` |
| `alert_action` | 处置审计轨迹 | `alert_id`、`action`（CREATE / ATTACH_TXN / ACCEPT / NOTE / CLOSE / ESCALATE）、`actor_id`、`actor_name`、`role`、`comment`、`at` |
| `processed_event`、`outbox_event` | common-core 迁移 | Flyway 同时加载 `classpath:db/common` |

### 5.4 监控规则（种子，阈值为可改参数）

金额口径统一用 **USD 等值**（`usdEquivalent`）；"主体" = 成交对手 `counterpartyCode`；日期口径 = `tradeDate`。

| 规则 | 动作 / 严重度 | 条件（params 默认值） |
|---|---|---|
| R-LARGE 大额 | ALERT / MEDIUM | 单笔 `usd_amount ≥ 1,000,000`（`threshold`） |
| R-STRUCT 可疑结构化 | ALERT / HIGH | `usd_amount ∈ [950,000, 1,000,000)`（`lower`、`upper`，上界不含）的成交称"临界笔"。当前笔是临界笔时评估：存在**任一包含当前笔 tradeDate 的连续 7 天窗口**（`windowDays=7`），同一主体在窗口内的临界笔 ≥ 3 笔（`minCount`）即命中。实现：取 `[tradeDate−6, tradeDate+6]` 内的临界笔，滑动 7 天窗口求最大笔数。这样事件乱序、补发、重放时，最后到达的那笔一定能触发（见 §5.4 注） |
| R-FREQ 短时高频 | ALERT / MEDIUM | 同一主体同一 `tradeDate` 的成交笔数 ≥ 20（`minCount`）；当前笔触发 |
| R-ROUND 整数金额 | RECORD_ONLY / LOW | 名义本金是 100,000 的整数倍（`multiple`）；只写命中记录、不生成告警 |

- 规则逐条评估，一笔可命中多条。停用的规则不评估。
- 规则参数修改只影响之后到达的事件。
- **参数取值范围**（裁决 Z）：`windowDays ∈ [1, 366]`，`minCount ∈ [1, 10000]`，金额类（`threshold`、`lower`、`upper`、`multiple`）> 0 且 ≤ 1,000,000,000,000；越界 → 400 `CMP-4001`。
- **归并**（防告警风暴）：
  - R-LARGE：每笔成交一条告警。
  - R-STRUCT / R-FREQ：同一 `(rule, subject)` 已有 OPEN 或 IN_PROGRESS 告警时，不新建，把新流水挂到该告警（`alert_txn` + `ATTACH_TXN` 审计，更新笔数与金额）。否则新建告警，挂上触发窗口内的符合条件流水，但**跳过已挂在同规则同主体任一告警上的流水**（已处置过的不重复提报）；当前笔总是挂上。已 CLOSED / ESCALATED 后再触发即走"新建"分支。
  - 追加流水不提升严重度；`ATTACH_TXN` 审计记录 + `updated_at` 即为提醒。
  - `rule_hit` 写给每一笔被挂上告警的流水（唯一 `(txn_id, rule_code)`，重复写忽略），所以"某笔命中了哪些规则"与告警关联口径一致。
- **乱序说明**：Treasury 按 dealNo 分区，同一主体的成交会乱序到达。R-STRUCT 采用"任一包含当前笔的窗口"判定后，无论到达顺序，最后到达的临界笔评估时窗口内已有全部笔，不会漏报。
- **非法载荷**：`counterpartyCode` 为空、`usdEquivalent` 为空或 ≤ 0、`notional` 为空或 ≤ 0 → 视为非法事件，**不重试直接进死信**，不写流水。
- **首次启动 offset**：消费组 `auto.offset.reset=earliest`。合规须覆盖全部成交，新部署时补监控 Kafka 中保留期内的历史成交（开发环境会因此对历次 e2e 的成交补出告警，属预期）。
- **并发正确性**：监听器并发数 = 分区数（3），同一对手的成交按 dealNo 分散在不同分区。处理每笔事件时先在事务内取按主体的事务级 advisory 锁（`pg_advisory_xact_lock(hash(subject))`），再写流水、评估聚合规则，保证同一主体串行、不漏数。

### 5.5 告警状态机与处置

```
OPEN ──受理(ACCEPT)──▶ IN_PROGRESS ──关闭(CLOSE)──▶ CLOSED
                            └──────升级(ESCALATE)──▶ ESCALATED
```

- 受理：`COMPLIANCE ≥ OPERATE`，仅 OPEN 可受理，受理人记为当前用户。
- 备注：`COMPLIANCE ≥ OPERATE`，OPEN / IN_PROGRESS 可加，必填内容。
- 关闭：`COMPLIANCE ≥ APPROVE`，仅 IN_PROGRESS；必填 `disposition`（`FALSE_POSITIVE` / `NO_FURTHER_ACTION` / `EXPLAINED`）与理由。
- 升级：`COMPLIANCE ≥ APPROVE`，仅 IN_PROGRESS；必填理由。ESCALATED 本步为终态（下一步接 SAR/STR）。
- **处置人**：关闭、升级、备注只能由受理人本人操作；`COMPLIANCE = ADMIN`（系统管理员）可处置任何人受理的告警，审计照常记录实际操作人。非受理人且非 ADMIN → 403（`CMP-4031`）。本步不做四眼复核（关闭不需第二人批准），留待 SAR/STR 步骤统一设计。
- 状态不符 → 409（新错误码 `CMP-4091`）；告警不存在 → 404（`CMP-4041`）；参数校验 → 400 `COM-4000`。状态变更用行锁 + `@Version`。
- 每个动作写 `alert_action`，角色取 `CurrentUser.primaryRole()`。

### 5.6 接口（服务内路径；经网关为 `/api/compliance/...`）

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/alerts?status=&rule=&subject=&page=&size=` | VIEW | 新的在前；分页默认 50、最大 200 |
| GET | `/alerts/{alertNo}` | VIEW | 含关联流水、处置轨迹 |
| POST | `/alerts/{alertNo}/accept` | OPERATE | |
| POST | `/alerts/{alertNo}/notes` | OPERATE | `{comment}` |
| POST | `/alerts/{alertNo}/close` | APPROVE | `{disposition, comment}` |
| POST | `/alerts/{alertNo}/escalate` | APPROVE | `{comment}` |
| GET | `/monitored-transactions?subject=&sourceRef=&page=&size=` | VIEW | 含每笔命中的规则 |
| GET | `/rules` | VIEW | 含 `version` |
| PUT | `/rules/{code}` | APPROVE | `{enabled, params, version?}`；校验参数键与取值；记 `updated_by`（显示名）并写变更历史；带 `version` 且与当前不一致 → 409 `CMP-4092`（不带则后写覆盖） |
| GET | `/rules/{code}/changes` | VIEW | 变更历史，新的在前；规则不存在 → 404 `CMP-4042` |

### 5.7 接入与配置

- infra：postgres 初始化新增 `compliance_db` 与账号；Nacos 新增 `service-compliance.yaml`；`import-config.sh` 一并导入。
- 网关：新增路由 `/api/compliance/** → ${bankace.gateway.compliance-uri:lb://service-compliance}`，StripPrefix=2，熔断同其它路由。
- service-compliance 引入 Redis（吊销检查，沿用第一步"无 Redis 即启动失败"的约束）。
- `scripts/run-local.sh` / `stop-local.sh` 纳入 compliance；README 更新。

### 5.8 测试与验收

- 单元：每条规则的边界（R-LARGE 恰好 1,000,000 命中、999,999.99 不中；R-STRUCT 区间上界 1,000,000 不计入、跨度 7 天的 3 笔命中而跨度 8 天不中、D10/D8/D9 乱序到达在第 3 笔时命中；R-FREQ 第 20 笔触发；R-ROUND 倍数判断），归并逻辑。
- 集成（Testcontainers PG/Kafka/Redis）：直接往主题发信封
  - 同一事件发两次 → 1 条流水、1 条告警；
  - 3 笔结构化拆分**并发**到达不同分区 → 恰好 1 条 R-STRUCT 告警、挂 3 笔；第 4 笔挂到同一告警；
  - 未知 eventType → 跳过；毒消息 → 进 DLT；
  - 规则停用后不再命中；
  - 状态机全部合法/非法流转与权限。
- e2e（经网关）：案例 1 成交对手为 `CITI_FX`、USD 等值 1,085,000 ≥ 1,000,000，必然命中 R-LARGE。在第一步案例 1 流程后，30 秒内 `GET /api/compliance/alerts?subject=CITI_FX&rule=R-LARGE` 出现含该 dealNo 的 OPEN 告警；zhaomin 登录 → 受理 → 关闭（FALSE_POSITIVE）成功；chenming（无合规权限）访问 → 403。

## 6. 留给实施的决定

- 事件契约模块的包名与 Treasury 是否内部复用其枚举。
- 重试次数与退避参数的具体值。
- `ALT` 序号起始值。
- 规则引擎的代码组织（策略接口 + 每条规则一个实现，建议）。
