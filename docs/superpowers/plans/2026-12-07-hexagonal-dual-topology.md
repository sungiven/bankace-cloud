# 六边形分层改造：单体与微服务双形态并行 — 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 iam / treasury / compliance 三个服务改为 domain / application / infra 四层结构，业务代码只有一份，同时产出一个单体 jar 与三个微服务 jar，两种形态行为一致。

**Architecture:** 形态由 classpath 决定：单体只依赖各服务的 domain/application/infra，微服务再加 `*-infra-kafka` 与 Nacos。跨上下文事件：业务代码用 `ApplicationEventPublisher` 发布具体信封类型；单体由 Spring Modulith 登记表 + AFTER_COMMIT 异步监听投递到合规；微服务由 `treasury-infra-kafka` 的 BEFORE_COMMIT 监听写现有 Outbox，经 `OutboxRelay` 发 Kafka。每个服务的表放在同名 schema，按模块各自跑 Flyway。

**Tech Stack:** Java 21、Spring Boot 3.5.16、Spring Cloud 2025.0.3、Spring Modulith 1.4.x、Spring Data JPA、Flyway、PostgreSQL 16、Redis、Kafka、ArchUnit、Testcontainers。

**Spec:** `docs/superpowers/specs/2026-12-07-hexagonal-dual-topology-design.md`

## Global Constraints

- 不改变任何业务行为、HTTP 路径与报文、错误码、权限矩阵、Kafka 主题 / key / 消息头（`eventType`、`eventId`、`traceId`）/ 信封 JSON 字段。
- 行为基准：起点 232 个测试（`./mvnw test` 全绿）。任何测试只能搬家、拆分或改写断言方式，不能删掉不补；每个任务的报告附「旧测试 → 新位置」对照表，测试总数只增不减。
- 业务代码（domain / application）里不得出现按形态分支的判断。
- 单体 jar 的依赖树中不得出现 `spring-kafka`、`kafka-clients`、`spring-cloud-starter-openfeign`、`com.alibaba.cloud`（Task 9 用 `dependency:tree` 校验）。
- 领域对象与 JPA 实体严格分离：domain 为纯 Java，无任何注解框架依赖；JPA 实体只在 `infra.persistence`。
- 跨上下文只经事件协作；同一上下文内部可以同事务。
- Spring Modulith 用与 Boot 3.5 配套的 1.4.x 最新补丁版，在根 pom 以 BOM 管理（`spring-modulith.version`）。
- 包名：服务内 `com.bankace.<svc>.domain..`、`com.bankace.<svc>.application..`、`com.bankace.<svc>.infra..`（Kafka 适配为 `com.bankace.<svc>.infra.kafka..`）；事件契约 `com.bankace.contracts.treasury`。
- schema 名：`iam`、`treasury`、`compliance`、`platform`（仅单体，存 Modulith 登记表）。
- 构建 / 测试命令：`export JAVA_HOME=$HOME/.sdkman/candidates/java/21.0.13.1.2-amzn PATH=$HOME/.sdkman/candidates/java/21.0.13.1.2-amzn/bin:$PATH`；需要 Docker 的命令包在 `sg docker -c '…'` 里（里面同样 export）。
- 提交信息用中文 conventional commits，末尾空一行加 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`。
- 开发栈：执行开始前由控制方停掉（`bash scripts/stop-local.sh`）。Task 2 起开发库表结构不兼容，开发库重置属于破坏性操作，只在 Task 10 经用户确认后执行；Task 1–9 的验证只用 Testcontainers。

## 与 spec 的两处差异（计划方裁决）

- Modulith 登记表只在单体装配（`spring-modulith-starter-jdbc` 只在 `apps/bankace-monolith`），因此 `platform` schema 只在单体库建。spec §5.5 写"两种形态都有"，但微服务里没有进程内监听者，这张表永远是空的。
- 单体未完成发布的重投用固定间隔（默认 30s，在 spec 规定的 60s 上限之内），不做逐条指数退避：Modulith 1.4 不记录每条发布的重试次数。

## Review Focus

1. 单体中合规处理失败不得影响成交：合规监听抛异常时，批准接口仍返回 200、成交为 BOOKED，故障恢复后告警补出 —— Task 9 `monolithComplianceFailureDoesNotAffectBooking`。
2. 成交事务回滚时事件不得外发、也不得进程内投递（例：批准时限额不足）—— Task 8 `rolledBackBookingEmitsNothing`。
3. 重构后 Kafka 消息与改造前逐字段一致（信封 9 个字段、key、三个消息头）—— Task 8 `outboxWireFormatUnchanged`。
4. 单体 URL 与网关一致：带前缀的公开路径可匿名访问，不带前缀的旧路径 404，受保护路径无 token 401 —— Task 9 `monolithPathParity`。
5. 按模块 Flyway：同一库中两个模块各有 V2 脚本互不冲突，重启幂等 —— Task 2 `modulesWithSameVersionMigrateIndependently`。

---

### Task 1: 公共层准备（common-kafka 拆分、ErrorCode 去框架、契约包改名、Modulith BOM）

**Files:**
- Merge: `git merge main`（只带入 `docs/业务代码分层与可演进规范.md` 与 `docs/samples/hexagonal-reference/`）
- Create: `common-kafka/pom.xml`；把 `common-core/src/main/java/com/bankace/common/consumer/**`（除 `InvalidEventException`、`EnvelopeReader`、`InfraFailures`）与 `common/outbox/**` 迁入 `common-kafka/src/main/java/com/bankace/common/{consumer,outbox}/`，包名不变；`db/common/V1_0_1__outbox_event.sql` 迁到 `common-kafka/src/main/resources/db/kafka/outbox/`
- Move: `InvalidEventException`、`EnvelopeReader`、`InfraFailures` → `common-core/src/main/java/com/bankace/common/event/`（单体的进程内监听也要用，不能留在 common-kafka）
- Modify: `common-core/.../error/ErrorCode.java`、`GlobalExceptionHandler.java`、四个 `*ErrorCode` 枚举
- Modify: `treasury-events/**` 包名 `com.bankace.treasury.events` → `com.bankace.contracts.treasury`（artifactId 不变），更新所有 import
- Modify: 根 `pom.xml`（`<module>common-kafka</module>`、Modulith BOM、`archunit.version` 1.3.x 最新）、`service-treasury/pom.xml`、`service-compliance/pom.xml`（加 common-kafka 依赖）
- Test: 迁移 `KafkaConsumerIntegrationTest`、`OutboxIntegrationTest` 到 common-kafka；`EnvelopeReaderTest`、`InfraFailuresTest` 留在 common-core

**Interfaces:**
- Produces: `public interface ErrorCode { String code(); int httpStatus(); }`（无 Spring import）；`BusinessException` 不变但已无框架依赖
- Produces: `com.bankace.common.event.InvalidEventException`、`com.bankace.common.event.EnvelopeReader`、`com.bankace.common.event.InfraFailures`
- Produces: 模块 `common-kafka`（artifactId `common-kafka`），自动配置 `KafkaConsumerAutoConfiguration`、`OutboxAutoConfiguration` 由它的 `AutoConfiguration.imports` 注册
- Produces: 契约包 `com.bankace.contracts.treasury`（`DealBooked`、`DealSubmitted`、`DealRejected`、`DealSide`、`DealEventTypes`、`TreasuryTopics`）

- [ ] **Step 1: 合并 main**：`git merge main`，确认只新增文档与样板目录（样板不进根 pom 的 `<modules>`）。
- [ ] **Step 2: 写失败测试** `common-core/src/test/java/com/bankace/common/error/ErrorCodeFrameworkFreeTest.java`：

```java
@Test void errorCodeHasNoSpringDependency() {
    JavaClasses classes = new ClassFileImporter().importPackages("com.bankace.common.error");
    noClasses().that().haveSimpleName("ErrorCode").or().haveSimpleName("BusinessException")
        .should().dependOnClassesThat().resideInAPackage("org.springframework..").check(classes);
}
```
（common-core 加 archunit 测试依赖）
- [ ] **Step 3: 运行确认失败**：`./mvnw -q -pl common-core test -Dtest=ErrorCodeFrameworkFreeTest` → FAIL（`ErrorCode` 依赖 `HttpStatus`）。
- [ ] **Step 4: 实现**：`ErrorCode.httpStatus()` 返回 int；`GlobalExceptionHandler` 用 `HttpStatus.valueOf(code.httpStatus())`；各枚举构造参数由 `HttpStatus.X` 改为 `HttpStatus.X.value()` 或直接整数。
- [ ] **Step 5: 拆 common-kafka、契约包改名、BOM**（见 Files）。common-core 的 pom 去掉 `spring-kafka` 依赖；`grep -r "org.springframework.kafka\|org.apache.kafka" common-core/src/main` 为空。
- [ ] **Step 6: 全量测试**：`sg docker -c '<export…>; ./mvnw -q test'` → BUILD SUCCESS，测试数 ≥ 232 + 1。
- [ ] **Step 7: 提交**（可拆为 merge、ErrorCode、common-kafka、契约改名四个提交）。

---

### Task 2: 按模块 schema 与按模块 Flyway

**Files:**
- Create: `common-core/src/main/java/com/bankace/common/persistence/{ModuleMigrationProperties.java, ModuleMigrations.java, ModuleMigrationsAutoConfiguration.java}`，在 `AutoConfiguration.imports` 注册
- Move: 各服务 `src/main/resources/db/migration/*` → `db/iam/`、`db/treasury/`、`db/compliance/`；`db/common/V1_0_2__processed_event.sql` → `db/common/processed/`
- Modify: `IdempotentHandler`（按消费者定位 schema）、`OutboxPublisher` / `OutboxRelay` / `OutboxAutoConfiguration`（`bankace.outbox.schema`）
- Modify: 所有 `@Table` 加 `schema`；所有原生 SQL（`DealNumberGenerator`、`PositionRepository`、`CounterpartyBalanceRepository`、`PermissionService`、`MonitoringService`、`AlertRepository`、`RuleHitRepository`）与测试辅助 SQL（`SeedReset` 等）显式带 schema
- Modify: 三个服务的 `application.yml` 与测试配置：`spring.flyway.enabled: false`，改为 `bankace.flyway.modules`
- Test: `common-core/src/test/java/com/bankace/common/persistence/ModuleMigrationsIT.java`、`IdempotentHandlerTest`（更新）

**Interfaces:**
- Produces: 配置

```yaml
bankace:
  flyway:
    modules:
      - name: treasury
        schema: treasury
        locations: [classpath:db/treasury, classpath:db/common/processed, classpath:db/kafka/outbox]
  idempotency:
    schemas: { compliance-monitor: compliance }   # 消费者名 → schema
  outbox:
    schema: treasury
```
- Produces: `ModuleMigrations implements InitializingBean`，bean 名 `moduleMigrations`；每个模块一个 Flyway：`schemas(schema)`、`defaultSchema(schema)`、`createSchemas(true)`、`locations(...)`、表名 `flyway_schema_history`；`entityManagerFactory` 通过 `EntityManagerFactoryDependsOnPostProcessor("moduleMigrations")` 依赖它
- Produces: `IdempotentHandler.handleOnce(String consumer, UUID eventId, Runnable action)` 签名不变；未配置 schema 的消费者抛 `IllegalStateException`；schema 名须匹配 `[a-z_]+`

- [ ] **Step 1: 写失败测试** `ModuleMigrationsIT`（Testcontainers PostgreSQL，测试资源里放 `db/test-a/V2__t.sql` 建表 `a_tab`、`db/test-b/V2__t.sql` 建表 `b_tab`）：

```java
@Test void modulesWithSameVersionMigrateIndependently() {
    run(); // 两个模块 a(schema a)、b(schema b)
    assertThat(count("select count(*) from a.flyway_schema_history where version='2'")).isEqualTo(1);
    assertThat(count("select count(*) from b.flyway_schema_history where version='2'")).isEqualTo(1);
    assertThat(tableExists("a", "a_tab")).isTrue();
    assertThat(tableExists("b", "b_tab")).isTrue();
    run(); // 再跑一次：幂等，不报错，历史行数不变
    assertThat(count("select count(*) from a.flyway_schema_history")).isEqualTo(1);
}
```
- [ ] **Step 2: 运行确认失败**（类不存在）。
- [ ] **Step 3: 实现** `ModuleMigrationProperties`（`List<Module> modules`，`Module(String name, String schema, List<String> locations)`）、`ModuleMigrations`、自动配置（存在 `DataSource` 与 `bankace.flyway.modules` 时生效）。
- [ ] **Step 4: 切换三个服务**：迁移脚本搬目录，配置改为 `bankace.flyway.modules`（iam：`db/iam` + `db/common/processed`；treasury：见上；compliance：`db/compliance` + `db/common/processed`），实体 `@Table(schema=...)`，原生 SQL 带 schema，`IdempotentHandler` / Outbox 带 schema。
- [ ] **Step 5: 更新 `IdempotentHandlerTest`**：断言写入 `<schema>.processed_event`；未配置消费者抛 `IllegalStateException`。
- [ ] **Step 6: 全量测试** → 全绿，测试数不减。
- [ ] **Step 7: 提交**。

---

### Task 3: 模块搬迁（四层骨架 + 启动模块，代码整体先放 infra）

纯搬迁任务：不改业务代码，只改模块归属与包名前缀，结束时全绿。

**Files:**
- Create: 聚合 pom `iam/pom.xml`、`treasury/pom.xml`、`compliance/pom.xml`；模块 `iam/iam-{domain,application,infra}`、`treasury/treasury-{domain,application,infra,infra-kafka}`、`compliance/compliance-{domain,application,infra,infra-kafka}`；`apps/pom.xml`、`apps/app-iam`、`apps/app-treasury`、`apps/app-compliance`
- Move: `service-<svc>/src/main/java/com/bankace/<svc>/<pkg>/**` → `<svc>/<svc>-infra/src/main/java/com/bankace/<svc>/infra/<pkg>/**`（包名加 `.infra`）；`db/<svc>` 迁移脚本 → `<svc>-infra/src/main/resources/db/<svc>/`
- Move: `DealBookedListener` → `compliance-infra-kafka/.../compliance/infra/kafka/`；`DealEventPublisher` 暂留 `treasury-infra`（`treasury-infra` 暂时依赖 common-kafka，Task 8 移除）
- Move: 主类 `IamApplication`、`TreasuryApplication`、`ComplianceApplication`（包名不变，仍为 `com.bankace.<svc>`）与 `application.yml` → `apps/app-<svc>`；`spring.application.name` 保持 `service-<svc>`
- Move: 测试 → `<svc>-infra/src/test/**`（Kafka 相关 IT → `compliance-infra-kafka`）；每个 infra 测试源里新增 `com.bankace.<svc>.<Svc>TestApplication`（`@SpringBootApplication`）与 `src/test/resources/application.yml`（复制服务配置，去掉 Nacos import）
- Delete: `service-iam/`、`service-treasury/`、`service-compliance/`
- Modify: 根 pom `<modules>`；`scripts/run-local.sh`（`SERVICES` 指向 `apps/app-*/target/app-*-0.1.0-SNAPSHOT.jar`，日志名仍用 `service-*`）、`stop-local.sh`、`README.md` 的模块说明

**Interfaces:**
- Produces: 每个服务的四层模块与包前缀；依赖方向 domain ← application ← infra ← infra-kafka；`apps/app-<svc>` 依赖 `<svc>-infra`（treasury、compliance 再加 `*-infra-kafka`）与 `spring-cloud-starter-alibaba-nacos-{discovery,config}`

- [ ] **Step 1: 建模块与 pom**，搬迁代码与测试（`git mv` 保留历史）。
- [ ] **Step 2: 编译**：`./mvnw -q -DskipTests package` → 成功；`apps/app-*/target/*.jar` 三个 jar 存在。
- [ ] **Step 3: 全量测试** → 全绿，测试数与 Task 2 结束时相同。
- [ ] **Step 4: 提交**。

---

### Task 4: 架构守护规则 + IAM 四层化

**Files:**
- Create: 模块 `common-archtest`（`com.bankace.common.arch.LayerRules`，archunit 为 compile 依赖；各 `*-infra` 以 test scope 引用）
- Create: `iam/iam-infra/src/test/java/com/bankace/iam/arch/LayeredArchitectureTest.java`（同样的测试在 Task 5、6 为 compliance、treasury 各建一份）
- Modify / Move: IAM 代码按下表拆层

| 层 | 内容（实施者按规则命名，报告列出映射） |
|---|---|
| `iam.domain` | 用户（`User`：id、username、显示名、角色、启用状态、密码哈希值）、权限矩阵计算（原 `PermissionService` 的纯计算部分）、登录失败锁定策略（阈值与窗口的判定，纯函数）、`IamErrorCode` |
| `iam.application` | 用例：登录、刷新、登出、查询当前用户、查询权限矩阵；出站端口：用户仓储、登录日志、refresh token 存储、登录失败计数存储、令牌签发、密码校验、吊销登记 |
| `iam.infra` | JPA 实体与仓储适配器（`infra.persistence`）、Redis 适配器（`infra.redis`）、JWT 签发与 JWKS（`infra.jwt`）、控制器（`infra.web`）、`DevPasswordInitializer`、配置类 |

**Interfaces:**
- Produces: `LayerRules.assertLayered(JavaClasses classes, String servicePackage, Set<String> otherServicePackages)`，检查：
  - `<svc>.domain..` 只依赖 `java..`、`<svc>.domain..`、`com.bankace.common.money..`、`com.bankace.common.error..`、`com.bankace.contracts..`
  - `<svc>.application..` 不依赖 `org.springframework.cloud..`、`org.springframework.kafka..`、`org.apache.kafka..`、`org.springframework.data..`、`org.springframework.web..`、`org.springframework.security..`、`jakarta.persistence..`、`feign..`、`com.alibaba..`、`<svc>.infra..`
  - 不依赖任何 `otherServicePackages` 下的类
  - `allowEmptyShould(true)`

- [ ] **Step 1: 写 `LayerRules` 的自测**（`common-archtest/src/test`：构造违规样例类 → `assertLayered` 抛 `AssertionError`；合规样例通过）。
- [ ] **Step 2: 写 IAM 的 `LayeredArchitectureTest`**：`assertLayered(importPackages("com.bankace.iam"), "com.bankace.iam", Set.of("com.bankace.treasury", "com.bankace.compliance"))`。
- [ ] **Step 3: 运行确认失败**：当前代码全在 infra，domain/application 为空 → 先通过；把一个领域类（如 `User`）移入 domain 后，确认带 JPA 注解的写法会让测试 FAIL，再改为纯 Java + `infra.persistence.UserJpaEntity` 映射。
- [ ] **Step 4: 按上表完成 IAM 拆层**；为 domain（权限矩阵、锁定策略）补纯单元测试（不起 Spring）；application 用例补至少一个使用内存假端口的单测（登录成功 / 密码错误计数 / 锁定）。
- [ ] **Step 5: 全量测试** → 全绿；IAM 原 6 个测试类全部保留（可调整包名）。
- [ ] **Step 6: 提交**。

---

### Task 5: 合规四层化

**Files:**
- Modify / Move: 合规代码按下表拆层；`compliance-infra/src/test/java/com/bankace/compliance/arch/LayeredArchitectureTest.java`

| 层 | 内容 |
|---|---|
| `compliance.domain` | `RuleCode`、`RuleAction`、`Severity`、`MonitoringRule` 及四条规则、`RuleContext`、`RuleResult`、`RuleParamsValidator`、`TxnFacts`、规则定义（`RuleDefinition`：code、enabled、params、version、updatedBy、updatedAt）、规则变更记录、监控流水（`MonitoredTxn`）、告警聚合（`Alert`：状态机 + 受理人校验，动作产出审计记录）、`AlertStatus`、`Disposition`、`ComplianceErrorCode` |
| `compliance.application` | 用例：事件入账监控（`IngestDealUseCase`）、告警处置（受理 / 备注 / 关闭 / 升级）、告警与流水查询、规则查询与修改、规则变更历史；出站端口：流水、规则、告警、规则命中、规则变更的仓储，主体锁（advisory 锁），告警编号生成 |
| `compliance.infra` | JPA 实体与仓储适配器、主体锁与编号的 SQL 实现、控制器（`infra.web`）、视图 DTO |
| `compliance.infra.kafka` | `DealBookedListener`（只负责解析信封后调用 `IngestDealUseCase`） |

**Interfaces:**
- Consumes: `com.bankace.common.event.InvalidEventException`、`EnvelopeReader`（Task 1）；`IdempotentHandler`（Task 2）
- Produces: `com.bankace.compliance.application.IngestDealUseCase`：

```java
public interface IngestDealUseCase {
    /** 幂等入账并评估规则；非法载荷抛 InvalidEventException。须由实现自带 @Transactional。 */
    void ingest(EventEnvelope<DealBooked> envelope);
}
```

- [ ] **Step 1: 建 `LayeredArchitectureTest`**（他服务包：iam、treasury）。
- [ ] **Step 2: 迁移规则单测到 domain**：`LargeAmountRuleTest`、`StructuringRuleTest`、`FrequencyRuleTest`、`RoundAmountRuleTest`、`RuleParamsValidatorTest`、`RuleTestSupport` 移到 `compliance-domain/src/test`，不起 Spring。
- [ ] **Step 3: 写告警状态机单测** `compliance-domain/src/test/java/com/bankace/compliance/domain/alert/AlertTest.java`：OPEN→accept→IN_PROGRESS；IN_PROGRESS 上 accept 抛 `CMP-4091`；非受理人非 ADMIN close 抛 `CMP-4031`；ADMIN 可 close；close 必须带 disposition；ESCALATED 后任何动作抛 `CMP-4091`。先运行确认失败（`Alert` 不存在）。
- [ ] **Step 4: 完成拆层**，让 Step 3 与全部原 IT 通过。
- [ ] **Step 5: 全量测试** → 全绿，合规原 13 个测试类全部保留。
- [ ] **Step 6: 提交**。

---

### Task 6: Treasury 四层化（一）：参考数据、定价、限额、合同、报价

**Files:**
- Modify / Move: `treasury.infra.refdata`、`pricing`、`limits`、`contracts`、`trading` 中的报价部分（`Quote*`、`QuoteStore`）；`treasury-infra/src/test/java/com/bankace/treasury/arch/LayeredArchitectureTest.java`

| 层 | 内容 |
|---|---|
| `treasury.domain` | 币种、货币对、对手、营业日历（节假日判定）、Nostro 账户、对手余额、总账科目（纯对象）；`PricingEngine`、`PricingRequest/Result`、`Side`、`SpreadMethod`；限额线 / 占用、`LimitLevel` 与限额校验逻辑；用途合同与校验；`Quote` |
| `treasury.application` | 报价用例；限额、合同、参考数据的查询与占用服务；出站端口：各参考数据仓储、限额仓储、合同仓储、报价存储 |
| `treasury.infra` | JPA 实体与仓储适配器、报价存储实现、`QuoteController` |

**Interfaces:**
- Produces: application 层端口与服务，供 Task 7 的成交用例调用（实施者命名，报告列出）

- [ ] **Step 1: 建 `LayeredArchitectureTest`**（他服务包：iam、compliance）。
- [ ] **Step 2: 迁移纯单测**：`PricingEngineTest` 移到 `treasury-domain/src/test`。
- [ ] **Step 3: 补营业日历纯单测**（`BusinessCalendarTest`：周末与节假日跳过、起息日推算，用例取自 `BusinessCalendarIT` 的种子数据），先确认失败再实现。
- [ ] **Step 4: 完成本组拆层**，全部原 IT 通过。
- [ ] **Step 5: 全量测试** → 全绿。
- [ ] **Step 6: 提交**。

---

### Task 7: Treasury 四层化（二）：成交、记账、清算、查询

**Files:**
- Modify / Move: `trading`（除报价）、`booking`、`accounting`、`clearing`、`query`、`event/DealEventPublisher`

| 层 | 内容 |
|---|---|
| `treasury.domain` | 成交聚合（`Deal`：状态机 SUBMITTED→BOOKED / REJECTED、复核人不得为制单人等规则）、`DealStatus`、`DealNo`、交易前检查（`CheckCode`、`CheckLevel`、`CheckResult` 及判定逻辑）、记账分录生成（原 `AccountingService` 的纯计算）、`Mt300Builder`、`SwiftFormat`、头寸与 Nostro 计算、`TreasuryErrorCode` |
| `treasury.application` | 用例：提交、批准（同事务：限额占用 + 记账 + 清算 + 状态）、驳回、查询；出站端口：成交仓储、审计、编号生成、分录仓储、报文仓储、头寸仓储，以及事件端口 `DealEventPort` |
| `treasury.infra` | JPA 实体与仓储适配器、编号生成 SQL、控制器（`DealController`、`TreasuryQueryController`）、`DealEventPort` 的 Outbox 实现（暂时，由原 `DealEventPublisher` 改造） |

**Interfaces:**
- Produces: `com.bankace.treasury.application.port.DealEventPort`：

```java
public interface DealEventPort {
    void submitted(Deal deal);
    void rejected(Deal deal);
    void booked(Deal deal, int journalLines, String mt300Ref);
}
```
调用方必须在事务内调用（批准用例的同一事务）。

- [ ] **Step 1: 迁移纯单测**：`AccountingServiceTest`、`Mt300BuilderTest`、`SwiftFormatTest` 移到 `treasury-domain/src/test`。
- [ ] **Step 2: 写成交状态机单测** `DealTest`：SUBMITTED 可批准与驳回；BOOKED 上再批准抛对应 `TRE-` 错误码（取原 `DealService` 的码）；复核人等于制单人时批准被拒。先确认失败。
- [ ] **Step 3: 完成拆层**，`DealBookingIT`、`DealSubmitRejectIT`、`PreTradeCheckerIT`、`TreasuryQueryIT`、`LockTimeoutIT`、`SeedDataIT` 全部通过。
- [ ] **Step 4: 全量测试** → 全绿。
- [ ] **Step 5: 提交**。

---

### Task 8: 事件机制切换（信封类型、BEFORE_COMMIT 写 Outbox、单体进程内投递）

**Files:**
- Create: `treasury-events/src/main/java/com/bankace/contracts/treasury/{TreasuryEventEnvelope.java, DealSubmittedEnvelope.java, DealRejectedEnvelope.java, DealBookedEnvelope.java}`
- Create: `treasury-infra/.../infra/event/SpringDealEventPublisher.java`（实现 `DealEventPort`）；删除 Task 7 的 Outbox 实现，`treasury-infra` 去掉 common-kafka 依赖
- Create: `treasury-infra-kafka/.../infra/kafka/OutboxEventBridge.java`；outbox 迁移位置由 `treasury-infra-kafka` 提供（`classpath:db/kafka/outbox` 只在微服务配置里出现）
- Create: `compliance-infra/.../infra/event/DealBookedModuleListener.java`、`DeadLetterRecorder.java`；迁移 `db/compliance/V5__dead_letter_event.sql`
- Create: `common-core/src/main/resources/db/platform/V1__event_publication.sql`（从所选 Modulith 1.4.x 的 `spring-modulith-events-jdbc` jar 中的 `schema-postgresql.sql` 原样复制）
- Test: `treasury-infra-kafka/src/test/.../OutboxBridgeIT.java`、`compliance-infra/src/test/.../InProcessDeliveryIT.java`

**Interfaces:**
- Produces: `TreasuryEventEnvelope`（sealed interface，accessor：`eventId()`、`eventType()`、`eventVersion()`、`aggregateType()`、`aggregateId()`、`occurredAt()`、`producer()`、`traceId()`、`payload()`）；三个 record 字段顺序与 `EventEnvelope` 相同，payload 为对应契约类型；纯 Java
- Produces: `SpringDealEventPublisher`：`eventId = UUID.randomUUID()`、`eventVersion = 1`、`aggregateType = "Deal"`、`aggregateId = dealNo`、`producer = "service-treasury"`、`traceId = MDC.get("requestId")`，经 `ApplicationEventPublisher` 发布
- Produces: `OutboxEventBridge`：对三种信封各一个 `@TransactionalEventListener(phase = BEFORE_COMMIT)`，转为 `EventEnvelope` 后 `outbox.publish(TreasuryTopics.DEAL, aggregateId, envelope)`
- Produces: `DealBookedModuleListener`：`@Async @TransactionalEventListener(phase = AFTER_COMMIT)`，方法本身**不**加 `@Transactional`；转为 `EventEnvelope<DealBooked>` 调用 `IngestDealUseCase.ingest`：
  - `InvalidEventException` → `DeadLetterRecorder.record(consumer, envelopeJson, exception)`（自身 `REQUIRES_NEW`），正常返回；
  - `InfraFailures.isInfra(e)` 为真 → 原样抛出（发布保持未完成，等重投）；
  - 其它异常 → 最多 `bankace.compliance.in-process.max-attempts`（默认 5）次，间隔 1s 起翻倍、上限 10s，仍失败则按非法事件记死信。
- Produces: 表 `compliance.dead_letter_event(id bigserial pk, consumer text not null, event_id uuid, payload jsonb not null, error text not null, failed_at timestamptz not null default now())`

- [ ] **Step 1: 写失败测试** `OutboxBridgeIT`（Testcontainers PG + Kafka，装配 treasury-infra + treasury-infra-kafka）：

```java
@Test void outboxWireFormatUnchanged() {
    approveSeedDeal(); // 走批准用例
    ConsumerRecord<String,String> r = awaitRecord(TreasuryTopics.DEAL, dealNo, "DealBooked");
    assertThat(r.key()).isEqualTo(dealNo);
    assertThat(header(r, "eventType")).isEqualTo("DealBooked");
    assertThat(header(r, "eventId")).isEqualTo(json(r).get("eventId").asText());
    assertThat(fieldNames(json(r))).containsExactlyInAnyOrder("eventId","eventType","eventVersion",
        "aggregateType","aggregateId","occurredAt","producer","traceId","payload");
    assertThat(json(r).get("producer").asText()).isEqualTo("service-treasury");
}
@Test void rolledBackBookingEmitsNothing() {
    // 批准一笔超限额的成交 → 业务异常回滚
    assertThat(outboxRows(dealNo)).isZero();
}
@Test void submittedPrecedesBookedForSameDeal() { /* 同一 dealNo 的 DealSubmitted 先于 DealBooked 被消费 */ }
```
- [ ] **Step 2: 写失败测试** `InProcessDeliveryIT`（Testcontainers PG + Redis；`spring-modulith-starter-jdbc` 为测试依赖，platform 模块迁移 `classpath:db/platform`；在测试事务中发布 `DealBookedEnvelope`）：

```java
@Test void deliversAfterCommitAndIsIdempotent() { publishInTx(env); publishInTx(env);   // 同一 eventId 两次
    await().untilAsserted(() -> assertThat(monitoredTxnCount(dealNo)).isEqualTo(1)); }
@Test void invalidPayloadGoesToDeadLetterTable() { publishInTx(envWithNullCounterparty);
    await().untilAsserted(() -> assertThat(deadLetters(eventId)).isEqualTo(1));
    assertThat(incompletePublications()).isZero(); }
@Test void infraFailureKeepsPublicationIncompleteThenRecovers() {
    // IngestDealUseCase 用 @MockitoSpyBean，前 2 次抛 DataAccessResourceFailureException
    publishInTx(env);
    await().untilAsserted(() -> assertThat(incompletePublications()).isEqualTo(1));
    resubmitIncomplete();  // 调 IncompleteEventPublications.resubmitIncompletePublications(p -> true)，调用两次
    await().untilAsserted(() -> assertThat(monitoredTxnCount(dealNo)).isEqualTo(1));
    assertThat(deadLetters(eventId)).isZero(); }
@Test void rolledBackPublisherTxDeliversNothing() { publishInTxThenRollback(env);
    assertThat(monitoredTxnCount(dealNo)).isZero(); }
```
- [ ] **Step 3: 运行确认两组均失败**。
- [ ] **Step 4: 实现** 信封类型、`SpringDealEventPublisher`、`OutboxEventBridge`、`DealBookedModuleListener`、`DeadLetterRecorder`、V5 迁移、platform 迁移；`DealBookedListener`（Kafka）改为调用 `IngestDealUseCase`。
- [ ] **Step 5: 确认 `OutboxIntegrationTest`、`MonitoringIT`、`KafkaConsumerIntegrationTest` 等原有测试全部通过**（Outbox 保序、FAILED 阻塞、DLT、无限重试不变）。
- [ ] **Step 6: 全量测试** → 全绿。
- [ ] **Step 7: 提交**。

---

### Task 9: 单体装配

**Files:**
- Create: `apps/bankace-monolith/pom.xml`（依赖 `iam-infra`、`treasury-infra`、`compliance-infra`、`spring-modulith-starter-jdbc`、`spring-boot-starter-web`、Redis；**不**依赖任何 `*-infra-kafka`、Nacos、Feign）
- Create: `apps/bankace-monolith/src/main/java/com/bankace/BankaceMonolithApplication.java`（`@SpringBootApplication` + `@EnableAsync` + `@EnableScheduling`）
- Create: `.../monolith/MonolithPathPrefixConfig.java`（`WebMvcConfigurer.configurePathMatch`：`addPathPrefix("/api/iam", HandlerTypePredicate.forBasePackage("com.bankace.iam"))`，treasury、compliance 同理）
- Create: `.../monolith/IncompletePublicationResubmitter.java`（`@Scheduled(fixedDelayString = "${bankace.events.resubmit-interval:30s}")`，重投早于该间隔的未完成发布）
- Create: `apps/bankace-monolith/src/main/resources/application.yml`
- Test: `apps/bankace-monolith/src/test/java/com/bankace/{ModulithStructureTest.java, MonolithIT.java}`

**Interfaces:**
- Consumes: 全部 `*-infra`；Task 8 的进程内投递
- Produces: 单体配置要点（`application.yml`）：
  - `server.port: 8080`；`spring.application.name: bankace-monolith`；数据源 `jdbc:postgresql://localhost:5432/bankace_db`（用户 `bankace`）
  - `spring.flyway.enabled: false`；`bankace.flyway.modules`：`iam`（`db/iam`、`db/common/processed`）、`treasury`（`db/treasury`、`db/common/processed`）、`compliance`（`db/compliance`、`db/common/processed`）、`platform`（`db/platform`）
  - `spring.modulith.events.jdbc.schema: platform`；`spring.modulith.events.jdbc.schema-initialization.enabled: false`；`spring.modulith.events.republish-outstanding-events-on-restart: true`
  - `bankace.idempotency.schemas: { compliance-monitor: compliance }`
  - `bankace.security.jwk-set-uri: http://localhost:${server.port}/api/iam/.well-known/jwks.json`（本进程取公钥，不经网关）
  - `bankace.security.public-paths`：`/api/iam/auth/login`、`/api/iam/auth/refresh`、`/api/iam/.well-known/jwks.json`、`/actuator/health/**`
  - 其余业务配置（`bankace.business-date` 等）与 Nacos 中 `bankace-common.yaml`、各服务 yaml 的同名项取值一致

- [ ] **Step 1: 写失败测试** `ModulithStructureTest`：`ApplicationModules.of(BankaceMonolithApplication.class).verify()`；`com.bankace.common`、`com.bankace.contracts` 通过 `package-info.java` 上的 `@ApplicationModule(type = Type.OPEN)` 声明为共享。
- [ ] **Step 2: 写失败测试** `MonolithIT`（`@SpringBootTest(webEnvironment = RANDOM_PORT)`，Testcontainers PG + Redis）：

```java
@Test void monolithPathParity() {
    assertThat(post("/api/iam/auth/login", creds("chenming")).status()).isEqualTo(200);
    assertThat(get("/api/treasury/deals", null).status()).isEqualTo(401);
    assertThat(get("/deals", token).status()).isEqualTo(404);
    assertThat(get("/api/iam/.well-known/jwks.json", null).status()).isEqualTo(200);
}
@Test void dealBookedRaisesComplianceAlertInProcess() {
    // 报价 → 提交 → liuyang 批准 1,085,000 USD 的 CITI_FX 成交（FX 案例 1）
    await().atMost(30, SECONDS).untilAsserted(() ->
        assertThat(alerts("sourceRef=" + dealNo + "&rule=R-LARGE")).hasSize(1));
}
@Test void monolithComplianceFailureDoesNotAffectBooking() {
    // IngestDealUseCase @MockitoSpyBean：首次调用抛 CannotGetJdbcConnectionException
    assertThat(approve(dealNo).status()).isEqualTo(200);
    assertThat(deal(dealNo).get("status").asText()).isEqualTo("BOOKED");
    resubmitter.resubmit();
    await().untilAsserted(() -> assertThat(alerts("sourceRef=" + dealNo)).hasSize(1));
}
```
- [ ] **Step 3: 运行确认失败**。
- [ ] **Step 4: 实现** 单体模块、路径前缀、重投任务、配置。
- [ ] **Step 5: 依赖校验**：`./mvnw -q -pl apps/bankace-monolith dependency:tree -DoutputFile=target/tree.txt`，`grep -E "spring-kafka|kafka-clients|openfeign|com.alibaba.cloud" apps/bankace-monolith/target/tree.txt` 无输出。
- [ ] **Step 6: 全量测试** → 全绿。
- [ ] **Step 7: 提交**。

---

### Task 10: 构建 profile、脚本、infra、双形态 e2e、文档

**Files:**
- Modify: 根 `pom.xml`：profile `monolith`（common-core、common-archtest、treasury-events、各 domain/application/infra、`apps/bankace-monolith`）、`microservices`（全部 + `*-infra-kafka`、`apps/app-*`、`gateway`、common-kafka）；默认构建全部
- Modify: `infra/postgres/ensure-databases.sh`：新增角色与库 `bankace` / `bankace_db`（与其它库同样 REVOKE PUBLIC）
- Create: `scripts/run-monolith.sh`、`scripts/stop-monolith.sh`（只起 postgres、redis；JDK 21 检查同 `run-local.sh`；JWT 密钥同 `run-local.sh`；单体 8080 与网关冲突时提示先 `stop-local.sh`）
- Create: `scripts/reset-dev-databases.sh`（删除并重建 `iam_db`、`treasury_db`、`compliance_db`、`bankace_db`；脚本开头打印将删除的库并要求 `--yes`）
- Modify: `scripts/reset-treasury-data.sh`：表名带 `treasury.` schema；参数 `--db treasury_db|bankace_db`（默认 `treasury_db`）
- Modify: `e2e-tests/.../FxCase1E2ETest.java`：系统属性 `e2e.kafka` 的默认值由 `localhost:9092` 改为空串；第 3 步的 Kafka 订阅与第 7 步的 Kafka 断言只在它非空时执行，否则直接批准、跳过第 7 步；其余断言不变
- Modify: `README.md`（两种形态的构建、运行、e2e 命令；模块结构；新增事件消费者清单中的模块位置）、`infra/README.md`
- Modify: `docs/业务代码分层与可演进规范.md`：§3.2–3.4（按 classpath 选择形态，取消 `app.topology`）、§4（事务规则：跨上下文只走事件）、§5（事件：Modulith 只做进程内投递，Kafka 外发走 Outbox）、§6（模块结构：控制器在 infra，启动模块在 `apps/`）

- [ ] **Step 1: 构建验证**：`./mvnw -q -Pmonolith -DskipTests package` 只产出 `bankace-monolith.jar`；`./mvnw -q -Pmicroservices -DskipTests package` 产出三个 `app-*.jar` 与 `gateway.jar`。
- [ ] **Step 2: 全量测试**：`./mvnw -q verify` → 全绿，报告各模块测试数与总数（≥ 232 + 本计划新增）。
- [ ] **Step 3: 开发库重置（需用户确认后由控制方执行）**：`sg docker -c 'bash scripts/reset-dev-databases.sh --yes'`。
- [ ] **Step 4: 微服务形态 e2e 两轮**：`run-local.sh` 起栈；每轮 `reset-treasury-data.sh` 后 `./mvnw -q -Pe2e -pl e2e-tests -am test -De2e.kafka=localhost:9092` → PASS；`stop-local.sh`。
- [ ] **Step 5: 单体形态 e2e 两轮**：`run-monolith.sh`；每轮 `reset-treasury-data.sh --db bankace_db` 后 `./mvnw -q -Pe2e -pl e2e-tests -am test` → PASS；`stop-monolith.sh`。
- [ ] **Step 6: 恢复微服务开发栈**（`run-local.sh`），保持运行。
- [ ] **Step 7: 提交**。
