# BankAce Cloud 第二步：合规交易监控 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 新增 `service-compliance`（8083）作为首个事件消费者：订阅 `DealBooked` → 监控流水 → 4 条可配置规则 → 告警归并 → 预警队列状态机，经网关可查可处置。

**Architecture:** 抽出无 Spring 依赖的事件契约模块 `treasury-events`（生产/消费共用）；`common-core` 增加可复用的消费侧自动配置（信封解析、重试 + 死信、traceId → MDC）；`service-compliance` 用 `@KafkaListener` 消费，每条事件在一个本地事务内完成「幂等 → 主体 advisory 锁 → 写流水 → 规则评估 → 命中 / 告警归并」。规则为纯函数策略，参数存 DB（JSONB）。

**Tech Stack:** 同第一步：Java 21 · Spring Boot 3.5.16 · Spring Cloud 2025.0.3 · Spring Cloud Alibaba（Nacos）· Spring Kafka · JPA + Flyway · PostgreSQL 16 · Redis 7 · Kafka 4 · Testcontainers · Awaitility（Boot 管理版本）

**Spec:** `docs/superpowers/specs/2026-12-07-compliance-monitoring-design.md`（执行者须同时阅读）；第一步约定见 `docs/superpowers/specs/2026-12-04-minimal-loop-design.md`。

## Global Constraints

- 构建一律 `./mvnw`。Java：`export JAVA_HOME=$HOME/.sdkman/candidates/java/21.0.13.1.2-amzn PATH=$JAVA_HOME/bin:$PATH`（不 source sdkman）。`docker …` 与需要 Testcontainers 的 `./mvnw` 包 `sg docker -c '…'`。
- 端口：gateway 8080、iam 8081、treasury 8082、**compliance 8083**；容器端口沿用（PG 15432、Redis 16379、Nacos 8848、Kafka 9092，全部只绑 127.0.0.1）。
- 基础包 `com.bankace`；groupId `com.bankace`；版本 `0.1.0-SNAPSHOT`。
- 金额 `BigDecimal`；规则金额口径 = USD 等值（`usdEquivalent`）；主体 = `counterpartyCode`；日期口径 = `tradeDate`（缺失时用 `approvedAt` 按 `Asia/Almaty` 换算）。
- 错误体 `{code, message, details, traceId}`；新前缀 `CMP-`：`CMP-4001` 规则参数非法(400)、`CMP-4031` 非受理人(403)、`CMP-4041` 告警不存在(404)、`CMP-4042` 规则不存在(404)、`CMP-4091` 告警状态不允许该操作(409)。
- Kafka：源主题 `bankace.treasury.deal.v1`（3 分区，key = dealNo）；消费组 `compliance-monitor`；死信主题 `bankace.treasury.deal.v1.compliance-monitor.DLT`；`auto.offset.reset=earliest`。
- 幂等 consumer 名 `compliance-monitor`；本服务 `bankace.outbox.enabled=false`、`bankace.consumer.enabled=true`。
- 权限模块 `COMPLIANCE`：VIEW 查询；OPERATE 受理/备注；APPROVE 关闭/升级/改规则；ADMIN 可处置他人受理的告警。
- Flyway：common 迁移 `classpath:db/common`；本服务 `db/migration` 从 `V2__` 起，种子文件名含 `__seed_`。
- 测试不依赖 Nacos（`src/test/resources/application.yml` 关闭 nacos discovery/config/import-check）；IT 用 Testcontainers 单例 PG/Redis/Kafka + `TestJwtSupport`（common-core test-jar）。
- 不改变 Treasury 已发事件的 JSON 字段名与取值（只新增 `tradeDate`）。

## Review Focus

1. **同主体 3 笔临界成交乱序 / 并发到达不同分区**（D10、D8、D9）→ 恰好 1 条 R-STRUCT 告警、挂 3 笔（Task 5 `structuringAcrossPartitionsRaisesExactlyOneAlert`、Task 4 `structOutOfOrderTriggersOnLastArrival`）。
2. **同一事件重复投递 / 重放** → 1 条流水、1 条告警、命中记录不重复（Task 5 `duplicateEventIsProcessedOnce`）。
3. **毒消息或非法载荷**（JSON 坏、`usdEquivalent` 为空/≤0、对手为空）→ 不重试、进 DLT、不阻塞后续消息（Task 2 `poisonMessageGoesToDltWithoutRetry`、Task 5 `invalidPayloadGoesToDlt`）。
4. **数据库短暂不可用 / 处理异常** → 重试后成功不丢；重试耗尽进 DLT（Task 2 `transientFailureIsRetriedThenSucceeds`）。
5. **非受理人关闭别人的告警、状态非法流转、无合规权限用户访问** → 403 `CMP-4031` / 409 `CMP-4091` / 403（Task 6 `onlyAssigneeOrAdminCanClose`、`illegalTransitionsAre409`、`traderHasNoComplianceAccess`）。

---

## File Structure

```
pom.xml                                         modules += treasury-events, service-compliance
treasury-events/pom.xml                         仅 jackson-annotations（可选）依赖，无 Spring
treasury-events/src/main/java/com/bankace/treasury/events/
  DealSubmitted.java  DealRejected.java  DealBooked.java  DealSide.java
  DealEventTypes.java  TreasuryTopics.java
service-treasury/…/trading/event/DealEventPublisher.java    改用 treasury-events
common-core/src/main/java/com/bankace/common/event/EventJson.java   + USE_BIG_DECIMAL_FOR_FLOATS
common-core/src/main/java/com/bankace/common/consumer/
  EnvelopeReader.java  InvalidEventException.java
  ConsumerProperties.java  KafkaConsumerAutoConfiguration.java  TraceIdRecordInterceptor.java
infra/postgres/init/01-databases.sql            + compliance 账号与库
infra/postgres/ensure-databases.sh              幂等补建（已有数据卷时用）
infra/docker-compose.yml                        kafka-init + DLT 主题
infra/nacos/config/service-compliance.yaml
service-compliance/pom.xml
service-compliance/src/main/java/com/bankace/compliance/
  ComplianceApplication.java
  ComplianceErrorCode.java
  rule/      MonitoringRule.java RuleContext.java RuleResult.java RuleCode.java RuleAction.java Severity.java
             LargeAmountRule.java StructuringRule.java FrequencyRule.java RoundAmountRule.java
             RuleParamsValidator.java MonitoringRuleEntity.java MonitoringRuleRepository.java
  monitoring/ MonitoredTxnEntity.java MonitoredTxnRepository.java RuleHitEntity.java RuleHitRepository.java
             DealBookedListener.java MonitoringService.java TxnFacts.java
  alert/     AlertEntity.java AlertStatus.java Disposition.java AlertTxnEntity.java AlertActionEntity.java
             AlertRepository.java AlertTxnRepository.java AlertActionRepository.java
             AlertService.java AlertWorkflowService.java
  api/       AlertController.java MonitoringQueryController.java RuleController.java  (+ DTO records)
service-compliance/src/main/resources/application.yml
service-compliance/src/main/resources/db/migration/V2__compliance_schema.sql, V3__seed_monitoring_rules.sql
gateway/src/main/resources/application.yml      + compliance 路由
scripts/run-local.sh, scripts/stop-local.sh     + service-compliance:8083
e2e-tests/src/test/java/com/bankace/e2e/FxCase1E2ETest.java   + 合规段
README.md
```

---

### Task 1: 事件契约模块 `treasury-events` + `tradeDate`

**Files:**
- Create: `treasury-events/pom.xml`，`treasury-events/src/main/java/com/bankace/treasury/events/*.java`
- Modify: `pom.xml`（modules、dependencyManagement）、`service-treasury/pom.xml`、`service-treasury/…/trading/event/DealEventPublisher.java`（删除 `trading/event/DealBooked|DealSubmitted|DealRejected.java`）、`common-core/…/event/EventJson.java`
- Test: `treasury-events/src/test/java/com/bankace/treasury/events/DealEventsJsonTest.java`，`service-treasury` 现有 `DealSubmitRejectIT` / `DealBookingIT`

**Interfaces:**
- Produces:
  - `TreasuryTopics.DEAL = "bankace.treasury.deal.v1"`；`DealEventTypes.SUBMITTED = "DealSubmitted"`、`REJECTED = "DealRejected"`、`BOOKED = "DealBooked"`。
  - `enum DealSide { BUY, SELL }`。
  - `record DealBooked(String dealNo, String product, DealSide side, String pair, BigDecimal notional, BigDecimal clientRate, BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal usdEquivalent, String counterpartyCode, LocalDate tradeDate, LocalDate valueDate, String book, String contractNo, String makerId, String checkerId, Instant approvedAt, int journalLines, String mt300Ref)`。
  - `DealSubmitted`、`DealRejected`：字段与现有 Treasury 记录相同，`side` 类型改为 `DealSide`。
  - `EventJson.mapper()` 开启 `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS`。

- [ ] **Step 1: 写失败测试** `DealEventsJsonTest`
  - `dealBookedRoundTripsWithTradeDateAndExactAmounts`：用 `EventJson.mapper()` 序列化 `DealBooked`（notional `1000000`、clientRate `1.08540000`、usdEquivalent `1085000.00`、tradeDate `2026-11-11`），JSON 含 `"tradeDate":"2026-11-11"`、`"side":"BUY"`；反序列化后 `compareTo` 全等。
  - `legacyJsonWithoutTradeDateDeserializes`：不含 `tradeDate` 的 JSON → `tradeDate()` 为 null，其余字段正常。
  - `envelopeMapPayloadKeepsBigDecimal`：`EventJson.mapper().readValue(json, Map.class)` 中金额为 `BigDecimal` 而非 `Double`。
- [ ] **Step 2: 运行确认失败**：`./mvnw -q -pl treasury-events -am test` → 编译失败/FAIL。
- [ ] **Step 3: 实现** 契约模块（不依赖 Spring；如需注解只用 jackson-annotations）；`EventJson` 开启特性；`DealEventPublisher` 改用契约类型（`DealSide.valueOf(d.getSide().name())`），`booked` 传入 `tradeDate = d.getTradeDate()`，主题与类型名改用常量。
- [ ] **Step 4: 回归**：`sg docker -c './mvnw -q -pl service-treasury -am test'` → 全绿；`DealBookingIT` 增断言：outbox 中 DealBooked payload 含 `"tradeDate":"2026-11-11"`。
- [ ] **Step 5: Commit** `refactor(events): 抽出 treasury-events 事件契约模块，DealBooked 增加 tradeDate`

---

### Task 2: common-core 消费侧组件（信封解析、重试 + 死信、traceId）

**Files:**
- Create: `common-core/src/main/java/com/bankace/common/consumer/{EnvelopeReader,InvalidEventException,ConsumerProperties,KafkaConsumerAutoConfiguration,TraceIdRecordInterceptor}.java`
- Modify: `common-core/src/main/resources/META-INF/spring/…AutoConfiguration.imports`
- Test: `common-core/src/test/java/com/bankace/common/consumer/{EnvelopeReaderTest,KafkaConsumerIntegrationTest}.java`

**Interfaces:**
- Produces:
  - `EnvelopeReader(Map<String, Class<?>> payloadTypes)`；`Optional<EventEnvelope<?>> read(String json)`：未登记的 `eventType` → `Optional.empty()`；JSON 坏、缺 `eventId`/`eventType`、payload 无法映射 → 抛 `InvalidEventException`。
  - `InvalidEventException extends RuntimeException`（不可重试）。
  - `ConsumerProperties`（前缀 `bankace.consumer`）：`enabled`（默认 false）、`backoff.initial=1s`、`backoff.multiplier=2.0`、`backoff.max-interval=10s`、`backoff.max-elapsed=60s`。
  - `KafkaConsumerAutoConfiguration`（`bankace.consumer.enabled=true` 且有 Kafka 类与 `KafkaTemplate` 时生效）：注册 `DefaultErrorHandler`（`ExponentialBackOff` 按上述参数；`DeadLetterPublishingRecoverer` 目标主题 `<原主题>.<groupId>.DLT`、同分区号取模到 DLT 分区数，DLT 主题不存在时用分区 0；`InvalidEventException`、`DeserializationException`、`JsonProcessingException` 为 not-retryable），并通过 `ConcurrentKafkaListenerContainerFactory` 定制器挂上；注册 `TraceIdRecordInterceptor`：读头 `traceId` → MDC `requestId`，`afterRecord`/`failure` 时恢复。
- Consumes: `EventEnvelope`、`EventJson`（Task 1）。

- [ ] **Step 1: 写失败测试**
  - `EnvelopeReaderTest`：`knownTypeIsMappedToPayloadClass`、`unknownTypeIsSkipped`、`brokenJsonIsInvalid`、`missingEventIdIsInvalid`。
  - `KafkaConsumerIntegrationTest`（Testcontainers Kafka；测试内一个 `@KafkaListener`，groupId `it-consumer`）：
    - `poisonMessageGoesToDltWithoutRetry`：监听器抛 `InvalidEventException` → 调用次数 = 1，DLT `<topic>.it-consumer.DLT` 收到原消息。
    - `transientFailureIsRetriedThenSucceeds`：前 2 次抛 `RuntimeException`、第 3 次成功 → 调用 3 次，DLT 无消息（测试中把 backoff 调小）。
    - `exhaustedRetriesGoToDlt`：始终抛 `RuntimeException` → 最终进 DLT。
    - `traceIdHeaderIsVisibleInMdcDuringListener`：带头 `traceId=t-123` → 监听器内 `MDC.get("requestId")` = `t-123`，之后线程 MDC 已清。
- [ ] **Step 2: 运行确认失败**：`sg docker -c './mvnw -q -pl common-core test'`。
- [ ] **Step 3: 实现**（Kafka 相关类型只出现在嵌套条件配置中，沿用 `OutboxAutoConfiguration` 的写法，避免无 Kafka 的服务类加载失败）。
- [ ] **Step 4: 运行通过**，并全量 `sg docker -c './mvnw -q -pl common-core,service-iam,gateway,service-treasury -am test'` 不回归。
- [ ] **Step 5: Commit** `feat(common): 事件消费组件——信封解析、指数退避重试与死信、traceId 透传`

---

### Task 3: infra 与 service-compliance 骨架、Schema、规则种子

**Files:**
- Modify: `infra/postgres/init/01-databases.sql`、`infra/docker-compose.yml`（kafka-init 增建 DLT 主题，3 分区）、`infra/nacos/import-config.sh`（若是按文件列表导入）、`infra/README.md`、`pom.xml`
- Create: `infra/postgres/ensure-databases.sh`、`infra/nacos/config/service-compliance.yaml`、`service-compliance/pom.xml`、`ComplianceApplication.java`、`ComplianceErrorCode.java`、`application.yml`（main + test）、`V2__compliance_schema.sql`、`V3__seed_monitoring_rules.sql`、`rule/MonitoringRuleEntity.java`、`rule/MonitoringRuleRepository.java`
- Test: `service-compliance/src/test/java/com/bankace/compliance/{AbstractComplianceIT,SchemaAndSeedIT}.java`

**Interfaces:**
- Produces:
  - DB：`compliance_db` / 账号 `compliance/compliance`。`ensure-databases.sh`：通过 `docker compose -f infra/docker-compose.yml exec -T postgres psql -U postgres` 幂等创建缺失的角色与库（已存在则跳过），供已有数据卷的开发环境使用；`run-local.sh` 在 Task 7 调用它。
  - 表（spec §5.3）：`monitored_txn`（`source_ref` 唯一）、`monitoring_rule`（`code` 主键，`params jsonb`，`version`）、`rule_hit`（唯一 `(txn_id, rule_code)`）、`alert`（`alert_no` 唯一，`status`，`version`）、`alert_txn`（唯一 `(alert_id, txn_id)`）、`alert_action`；序列 `alert_no_seq`；索引 `monitored_txn(subject_code, trade_date)`、`alert(rule_code, subject_code, status)`、`alert(status, created_at)`。
  - 种子规则（spec §5.4，精确值）：
    - `R-LARGE` 大额 · ALERT · MEDIUM · `{"threshold":1000000}`
    - `R-STRUCT` 可疑结构化 · ALERT · HIGH · `{"lower":950000,"upper":1000000,"windowDays":7,"minCount":3}`
    - `R-FREQ` 短时高频 · ALERT · MEDIUM · `{"minCount":20}`
    - `R-ROUND` 整数金额 · RECORD_ONLY · LOW · `{"multiple":100000}`
  - `ComplianceErrorCode`：见 Global Constraints 的 5 个 `CMP-` 码。
  - `application.yml`：端口 8083；Flyway `classpath:db/migration,classpath:db/common`；`ddl-auto: validate`；`bankace.outbox.enabled=false`、`bankace.consumer.enabled=true`；Kafka consumer `group-id: compliance-monitor`、`auto-offset-reset: earliest`、String 反序列化；Hikari `connection-init-sql: SET lock_timeout = '3s'`（同 treasury）。
  - `AbstractComplianceIT`：单例 PG/Redis/Kafka 容器 + `TestJwtSupport`；`tokenFor(username, roles, perms)`；`KafkaTemplate<String,String>` 发送工具 `sendEnvelope(String key, String json)`。
- Consumes: common-core（安全、错误、幂等迁移）、`treasury-events`。

- [ ] **Step 1: 写失败测试** `SchemaAndSeedIT`：`contextStartsAndMigrationsApply`；`fourRulesSeededWithExactParams`（逐条比对上表）；`actuatorHealthIsPublicAndApiRequiresToken`（`/actuator/health` 200，`/rules` 无令牌 401）。
- [ ] **Step 2: 运行确认失败**：`sg docker -c './mvnw -q -pl service-compliance -am test'`。
- [ ] **Step 3: 实现** 模块骨架、迁移、种子、配置；infra 变更。对正在运行的开发栈执行 `bash infra/postgres/ensure-databases.sh`（经 `sg docker`）并 `docker compose up -d --wait`（重建 kafka-init 以创建 DLT 主题），执行 `infra/nacos/import-config.sh` 导入新配置。
- [ ] **Step 4: 运行通过**。
- [ ] **Step 5: Commit** `feat(compliance): 服务骨架、合规库 Schema 与监控规则种子；infra 新增 compliance 库与 DLT 主题`

---

### Task 4: 规则引擎（纯函数）

**Files:**
- Create: `rule/{MonitoringRule,RuleContext,RuleResult,RuleCode,RuleAction,Severity,LargeAmountRule,StructuringRule,FrequencyRule,RoundAmountRule,RuleParamsValidator}.java`，`monitoring/TxnFacts.java`
- Test: `service-compliance/src/test/java/com/bankace/compliance/rule/{LargeAmountRuleTest,StructuringRuleTest,FrequencyRuleTest,RoundAmountRuleTest,RuleParamsValidatorTest}.java`

**Interfaces:**
- Produces:
  - `record TxnFacts(Long id, String sourceRef, String subjectCode, LocalDate tradeDate, BigDecimal notional, BigDecimal usdAmount)`。
  - `RuleContext`：`TxnFacts current()`、`List<TxnFacts> subjectTxnsBetween(LocalDate from, LocalDate to)`（含当前笔；由 Task 5 用仓库实现，单测用内存实现）。
  - `interface MonitoringRule { RuleCode code(); Optional<RuleResult> evaluate(RuleContext ctx, Map<String,Object> params); }`
  - `record RuleResult(RuleCode code, List<TxnFacts> involved, Map<String,Object> details)`：`involved` 为应挂上告警的流水（R-LARGE / R-ROUND / R-FREQ 只含当前笔；R-STRUCT 含触发窗口内全部临界笔）；`details` 含阈值快照与计算值。
  - `RuleParamsValidator.validate(RuleCode, Map<String,Object>)`：键必须齐全且无多余；金额正数；计数/天数为正整数；R-STRUCT `lower < upper`；违者抛 `BusinessException(CMP-4001)`。
- 规则语义（spec §5.4）：
  - R-LARGE：`usdAmount ≥ threshold`。
  - R-STRUCT：当前笔临界（`lower ≤ usd < upper`）时取 `[t−(windowDays−1), t+(windowDays−1)]` 内临界笔，对每个起点 `s ∈ [t−(windowDays−1), t]` 计算 `[s, s+windowDays−1]` 内笔数，最大值 ≥ `minCount` 即命中，`involved` 取笔数最大的窗口（并列取最早起点）。
  - R-FREQ：同主体同 `tradeDate` 笔数 ≥ `minCount`。
  - R-ROUND：`notional` 是 `multiple` 的整数倍（`remainder == 0`）。

- [ ] **Step 1: 写失败测试**（精确值）
  - `LargeAmountRuleTest`：`exactlyThresholdHits`（1000000.00）、`justBelowMisses`（999999.99）、`case1Hits`（1085000.00）。
  - `StructuringRuleTest`：`threeInSevenDaysHit`（D1、D4、D7 各 980000）、`spanOfEightDaysMisses`（D1、D4、D8）、`upperBoundExcluded`（第 3 笔恰为 1000000 → 不评估/不中）、`lowerBoundIncluded`（950000）、`structOutOfOrderTriggersOnLastArrival`（库中已有 D10、D8，当前 D9 → 命中，involved = 3 笔）、`nonBorderlineCurrentIsNotEvaluated`（当前 500000，窗口内已有 3 笔临界 → 不命中）。
  - `FrequencyRuleTest`：`twentiethTxnSameDayHits`、`nineteenMisses`、`otherDaysNotCounted`。
  - `RoundAmountRuleTest`：`multipleHits`（1000000）、`nonMultipleMisses`（1050001）、`case1NotionalHits`。
  - `RuleParamsValidatorTest`：`missingKeyRejected`、`extraKeyRejected`、`negativeThresholdRejected`、`structLowerNotBelowUpperRejected`、`fractionalMinCountRejected`。
- [ ] **Step 2: 运行确认失败**：`./mvnw -q -pl service-compliance -am test -Dtest='*RuleTest,RuleParamsValidatorTest' -Dsurefire.failIfNoSpecifiedTests=false`。
- [ ] **Step 3: 实现**（参数取值统一 `new BigDecimal(String.valueOf(v))`，计数用 `intValueExact`）。
- [ ] **Step 4: 运行通过**。
- [ ] **Step 5: Commit** `feat(compliance): 监控规则引擎——大额/结构化拆分/高频/整数金额`

---

### Task 5: 事件消费、监控流水、命中与告警归并

**Files:**
- Create: `monitoring/{MonitoredTxnEntity,MonitoredTxnRepository,RuleHitEntity,RuleHitRepository,DealBookedListener,MonitoringService}.java`，`alert/{AlertEntity,AlertStatus,Disposition,AlertTxnEntity,AlertActionEntity,AlertRepository,AlertTxnRepository,AlertActionRepository,AlertService}.java`
- Test: `service-compliance/src/test/java/com/bankace/compliance/monitoring/MonitoringIT.java`

**Interfaces:**
- Consumes: `EnvelopeReader`、`InvalidEventException`（Task 2），`IdempotentHandler.handleOnce(consumer, eventId, Runnable)`，规则（Task 4），`DealBooked`、`TreasuryTopics`、`DealEventTypes`（Task 1）。
- Produces:
  - `DealBookedListener`：`@KafkaListener(topics = TreasuryTopics.DEAL, groupId = "compliance-monitor", concurrency = "3")`，入参 String；`EnvelopeReader` 只登记 `DealBooked`；未知类型直接返回；交给 `MonitoringService.ingest(EventEnvelope<DealBooked>)`。
  - `MonitoringService.ingest(EventEnvelope<DealBooked> env)`：`@Transactional`；先校验载荷（对手为空、`usdEquivalent` 为空或 ≤ 0、`notional` 为空 → `InvalidEventException`）；`idempotent.handleOnce("compliance-monitor", env.eventId(), …)` 内：`SELECT pg_advisory_xact_lock(hashtext('cmp:' || :subject))` → 写 `monitored_txn`（`tradeDate` 缺失时用 `approvedAt` 换算 `Asia/Almaty`）→ 对每条启用规则 `evaluate` → 命中则交 `AlertService`。
  - `AlertService.onHit(MonitoringRuleEntity rule, RuleResult result)`：
    - 对 `result.involved()` 每笔写 `rule_hit`（`ON CONFLICT DO NOTHING`）。
    - `RECORD_ONLY` → 结束。
    - R-LARGE → 新建告警（每笔一条）。
    - R-STRUCT / R-FREQ → 查同 `(rule, subject)` 且状态 OPEN/IN_PROGRESS 的告警（`FOR UPDATE`）：有则把未挂的 `involved` 挂上（每挂一笔写 `ATTACH_TXN` 动作），更新 `txn_count`、`total_usd_amount`、`updated_at`；无则新建，挂上 `involved` 中**未挂在同规则同主体任一告警上**的流水，当前笔总挂。
    - 新建告警：`alert_no = "ALT-" + tradeDate.getYear() + "-" + nextval('alert_no_seq')`，状态 OPEN，严重度取规则，写 `CREATE` 动作（actor `system`）。
- 告警金额 = 所挂流水 `usd_amount` 之和；`txn_count` = 所挂笔数。

- [ ] **Step 1: 写失败测试** `MonitoringIT`（经 Kafka 发信封，Awaitility 最多 20s）：
  - `case1RaisesLargeAlertAndRoundRecord`：CITI_FX，usd 1085000、notional 1000000 → 1 条 R-LARGE OPEN 告警（金额 1085000、1 笔）+ R-ROUND 命中记录且无 R-ROUND 告警。
  - `duplicateEventIsProcessedOnce`：同一信封发两次 → `monitored_txn` 1 行、告警 1 条、`rule_hit` 无重复。
  - `structuringAcrossPartitionsRaisesExactlyOneAlert`：同主体 3 笔临界（dealNo 不同 → 落不同分区）几乎同时发出 → 恰好 1 条 R-STRUCT 告警、`txn_count=3`；再发第 4 笔临界 → 仍 1 条告警、`txn_count=4`、含 `ATTACH_TXN` 动作。
  - `closedAlertIsNotReusedAndOldTxnsNotReattached`：把上面的告警直接置 CLOSED（SQL），再来一笔临界 → 新告警，只挂新的那笔（旧 4 笔已挂过不再挂；此时窗口内 5 笔仍 ≥3 故命中）。
  - `unknownEventTypeIsSkipped`：发 `DealSubmitted` 信封 → 无流水，`processed_event` 不写，消费位点前进（随后发的 DealBooked 正常处理）。
  - `invalidPayloadGoesToDlt`：`usdEquivalent` 为 null → DLT 收到、无流水。
  - `disabledRuleDoesNotHit`：把 R-LARGE `enabled=false` 后发大额 → 无 R-LARGE 告警（测试后恢复）。
  - `legacyEventWithoutTradeDateUsesApprovedAt`：无 `tradeDate`，`approvedAt=2026-11-10T20:30:00Z` → 流水 `trade_date=2026-11-11`（阿拉木图 UTC+5）。
  - 测试间隔离：每个测试用独立主体代码（如 `IT_<uuid8>`），不依赖清库。
- [ ] **Step 2: 运行确认失败**：`sg docker -c './mvnw -q -pl service-compliance -am test -Dtest=MonitoringIT'`。
- [ ] **Step 3: 实现**。
- [ ] **Step 4: 运行通过**，并跑整个模块。
- [ ] **Step 5: Commit** `feat(compliance): 消费 DealBooked——幂等、主体串行、规则评估与告警归并`

---

### Task 6: 预警处置状态机与查询 / 规则接口

**Files:**
- Create: `alert/AlertWorkflowService.java`，`api/{AlertController,MonitoringQueryController,RuleController}.java` 与 DTO records
- Test: `service-compliance/src/test/java/com/bankace/compliance/api/{AlertWorkflowIT,ComplianceQueryIT,RuleApiIT}.java`

**Interfaces:**
- Consumes: Task 3/5 实体与仓库；`@RequirePermission(Module.COMPLIANCE, …)`、`CurrentUsers.current()`。
- Produces（spec §5.5、§5.6）：
  - `GET /alerts?status=&rule=&subject=&page=&size=`（VIEW，`created_at desc, id desc`，size 默认 50 最大 200，非法 → 400 `COM-4000`）→ `AlertSummary{alertNo, ruleCode, subjectCode, severity, status, totalUsdAmount, txnCount, assigneeName, createdAt, updatedAt}`
  - `GET /alerts/{alertNo}`（VIEW）→ `AlertDetail{…summary, disposition, txns:[{sourceRef, tradeDate, usdAmount, notional, pair, side}], actions:[{action, actorName, role, comment, at}]}`；不存在 → 404 `CMP-4041`
  - `POST /alerts/{alertNo}/accept`（OPERATE）：仅 OPEN；置 IN_PROGRESS，assignee = 当前用户
  - `POST /alerts/{alertNo}/notes {comment}`（OPERATE）：OPEN / IN_PROGRESS；comment 必填
  - `POST /alerts/{alertNo}/close {disposition, comment}`（APPROVE）：仅 IN_PROGRESS；`disposition ∈ {FALSE_POSITIVE, NO_FURTHER_ACTION, EXPLAINED}`；comment 必填
  - `POST /alerts/{alertNo}/escalate {comment}`（APPROVE）：仅 IN_PROGRESS → ESCALATED
  - 备注 / 关闭 / 升级：操作人须为受理人，或持 `COMPLIANCE=ADMIN`；否则 403 `CMP-4031`（IN_PROGRESS 才有受理人；OPEN 时备注不校验受理人）
  - 状态不符 → 409 `CMP-4091`；所有状态变更 `findForUpdate`（PESSIMISTIC_WRITE）+ `@Version`；每个动作写 `alert_action`（role = `primaryRole()`，空时 `UNKNOWN`）
  - `GET /monitored-transactions?subject=&sourceRef=&page=&size=`（VIEW）→ `{sourceRef, subjectCode, tradeDate, pair, side, notional, usdAmount, receivedAt, hits:[ruleCode]}`（命中批量取，避免 N+1）
  - `GET /rules`（VIEW）→ `{code, name, category, action, severity, enabled, params, updatedBy, updatedAt}`
  - `PUT /rules/{code} {enabled, params}`（APPROVE）：`RuleParamsValidator` 校验；不存在 → 404 `CMP-4042`；记 `updated_by`

- [ ] **Step 1: 写失败测试**（告警数据用 Task 5 的 Kafka 路径或直接 SQL 造数）
  - `AlertWorkflowIT`：`acceptThenCloseHappyPath`（zhaomin：OPEN→IN_PROGRESS→CLOSED，动作轨迹 CREATE/ACCEPT/CLOSE，role = COMPLIANCE_OFFICER）、`escalateFromInProgress`、`illegalTransitionsAre409`（OPEN 直接 close；CLOSED 再 accept；ESCALATED 再 close）、`onlyAssigneeOrAdminCanClose`（另一合规用户 403 `CMP-4031`；ADMIN 200）、`closeRequiresDispositionAndComment`（400 `COM-4000`）、`unknownAlertIs404`、`concurrentAcceptOnlyOneWins`（两线程同时 accept → 一个 200、一个 409）。
  - `ComplianceQueryIT`：`alertsFilterByStatusRuleSubject`、`pagingBoundsAre400`（size=201、page=-1、status=BOGUS）、`monitoredTxnShowsHits`、`traderHasNoComplianceAccess`（TREASURY 权限令牌访问 `/alerts` → 403）。
  - `RuleApiIT`：`updateThresholdAppliesToNextEvent`（R-LARGE 阈值改 2000000 后发 1085000 → 无告警；恢复）、`invalidParamsAre400Cmp4001`、`unknownRuleIs404`、`viewCannotUpdate`（403）。
- [ ] **Step 2: 运行确认失败**。
- [ ] **Step 3: 实现**。
- [ ] **Step 4: 运行通过**，整个模块全绿。
- [ ] **Step 5: Commit** `feat(compliance): 预警队列状态机、处置留痕与查询/规则配置接口`

---

### Task 7: 网关路由、本地运行脚本、端到端验收、README

**Files:**
- Modify: `gateway/src/main/resources/application.yml`、`gateway/src/test/…/GatewayRoutingIT.java`、`scripts/run-local.sh`、`scripts/stop-local.sh`、`e2e-tests/src/test/java/com/bankace/e2e/FxCase1E2ETest.java`、`README.md`

**Interfaces:**
- Consumes: 运行中的全栈。
- Produces:
  - 网关路由 `id: compliance`，`uri: ${bankace.gateway.compliance-uri:lb://service-compliance}`，`Path=/api/compliance/**`，`StripPrefix=2`，`CircuitBreaker name: compliance → forward:/fallback/compliance`。
  - `run-local.sh`：启动前调用 `infra/postgres/ensure-databases.sh`；`SERVICES` 加 `service-compliance:8083`（在 gateway 之前）；`stop-local.sh` 同步。

- [ ] **Step 1: 网关测试** `GatewayRoutingIT.complianceRouteStripsPrefix`（MockWebServer 作为 compliance 上游，`/api/compliance/alerts` → 上游收到 `/alerts`）。
- [ ] **Step 2: e2e 扩展**（在 `fxCase1EndToEndThroughGateway` 的 Kafka 断言之后、登出之前插入）：
  - 30s 内轮询 `GET /api/compliance/alerts?subject=CITI_FX&rule=R-LARGE&status=OPEN`（zhaomin 令牌）出现一条告警，其详情 `txns` 含本次 dealNo、`totalUsdAmount = 1085000`。
  - `GET /api/compliance/monitored-transactions?sourceRef=<dealNo>` 的 `hits` 含 `R-LARGE` 与 `R-ROUND`。
  - zhaomin：`accept` → 200；`close {disposition: FALSE_POSITIVE, comment}` → 200；详情状态 CLOSED。
  - chenming 令牌 `GET /api/compliance/alerts` → 403。
- [ ] **Step 3: 起全栈**：`sg docker -c 'bash scripts/stop-local.sh; bash scripts/run-local.sh'` → 四个服务 health UP。
- [ ] **Step 4: 运行验收两轮**：每轮 `sg docker -c 'bash scripts/reset-treasury-data.sh'` 后 `sg docker -c './mvnw -q -Pe2e -pl e2e-tests -am test'` → 两轮 PASS。
- [ ] **Step 5: README**：服务列表加 compliance（8083）、合规账号 zhaomin、合规接口示例（查告警、受理、关闭）、死信主题与排查说明。
- [ ] **Step 6: 全量回归**：先 `bash scripts/stop-local.sh`，`sg docker -c './mvnw -q verify'` → BUILD SUCCESS（记录各模块测试数），再 `run-local.sh` 恢复运行。
- [ ] **Step 7: Commit** `feat(gateway,e2e): 合规路由与端到端验收（成交 → 合规告警 → 处置）；README`
