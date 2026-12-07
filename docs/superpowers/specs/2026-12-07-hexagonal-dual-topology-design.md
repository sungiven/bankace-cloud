# 六边形分层改造：单体与微服务双形态并行 — 设计

- 日期：2026-12-07
- 状态：已确认
- 依据：主线 `docs/业务代码分层与可演进规范.md`（commit b5741cb，下称"分层规范"）及其样板 `docs/samples/hexagonal-reference/`；`docs/架构设计.md`
- 基线代码：分支 `feature/compliance-monitoring`（第一步最小闭环 + 第二步合规监控，232 个测试全绿）

## 1. 意图与动机

用户的开发方式：**先用单体开发，确保业务正确性；之后再拆分，并且单体与微服务两种形态长期并行运行**。需求变动时只改一处业务代码，两种形态同时生效，不允许"两边各改一遍"。

"并行运行"的含义已确认为 **A**：同一环境同一时刻只跑一种形态，各用各的数据（例：开发、测试跑单体，预发、生产跑微服务）；CI 中两种形态都起，各跑一遍同一套 e2e。不支持两种形态共享同一套数据同时在线。

实现路线已确认为 **方案 2**：完全按分层规范——每个服务分 domain / application / infrastructure / bootstrap 四层，跨上下文领域事件改用 Spring Modulith。

## 2. 目标、非目标、反目标

**目标**
1. 现有三个业务服务（iam、treasury、compliance）全部改为四层结构，业务代码只有一份。
2. 产出两种可运行形态：
   - 单体：一个 `bankace-monolith.jar`，只依赖 PostgreSQL + Redis。
   - 微服务：`app-iam`、`app-treasury`、`app-compliance` 三个 jar + 现有 `gateway`，依赖 PostgreSQL、Redis、Kafka、Nacos。
3. 对外接口完全一致：单体暴露与网关相同的 `/api/{模块}/...` 路径，同一套 e2e 不改代码即可对两种形态各跑一遍。
4. 边界由测试守住：ArchUnit 守四层依赖方向，Spring Modulith 守模块间依赖。
5. 跨上下文事件在两种形态下语义一致：提交后异步、至少一次投递、消费端幂等。

**非目标**
- 不改变任何业务行为、接口契约、错误码、权限矩阵。现有测试就是行为基准。
- 不新增业务功能，不处理第一步遗留的两个会计问题。
- 不支持两种形态共享同一套数据同时在线（见 §1）。
- 单体不复刻网关专属能力：登录限流、熔断、真实 IP 透传、网关层吊销检查（服务内的 JWT 验签与吊销检查照常生效）。单体只用于开发、测试环境。

**反目标（出现即视为失败，即使能跑）**
- 业务代码里出现 `if (单体) … else …` 之类按形态分支的判断。
- 单体里跨上下文的调用与调用方共享同一事务，靠回滚保证一致：这会让单体与微服务的行为不同，拆分后才暴露问题；而且合规出错会回滚成交，违反"合规不得影响成交主链路"。
- 第二步已验证的消费可靠性退化：非法事件进死信、基础设施故障无限重试不丢事件、按主体串行加锁。
- 单体 jar 的 classpath 上出现 Kafka、Feign、Nacos，靠配置关掉。

## 3. 约束

- Java 21；Spring Boot 3.5.16；Spring Cloud 2025.0.3；Spring Cloud Alibaba 沿用现值。Spring Modulith 选与 Boot 3.5 配套的 1.4.x（不用样板里的 1.2.5，样板基于 Boot 3.3.5）。
- Maven 多模块，统一 `./mvnw`；JDK 21 通过 sdkman。
- 包名沿用正式工程的 `com.bankace.*`；样板的 `com.bankace.core.*` 不引入。
- 现有 Kafka 主题、信封 JSON 格式、DLT 命名（`<topic>.<group>.DLT`）不变，便于 DLT 回灌与后续消费者照抄。
- 第二步的裁决（尤其 Y、Z、AA、W、X）继续有效。

## 4. 方案对比（已选方案 2）

| 方案 | 内容 | 取舍 |
|---|---|---|
| 1 | 只拆外壳：每服务 `core` + `kafka` 适配模块；沿用 Outbox，单体在进程内投递 | 改造量中等、风险低；但服务内部不分层，与分层规范部分不一致 |
| **2（选定）** | 四层 + Spring Modulith 事件 | 与分层规范完全一致，领域层可纯单测，边界约束最严；改造量最大，需重新归位全部业务类 |
| 3 | 单体只合并进程，事件仍走 Kafka | 改动最小、语义完全一致；但单体开发仍需 Kafka，失去单体的主要价值 |

## 5. 设计

### 5.1 模块布局

```
bankace-cloud/
├─ common-core/              错误码、Money、安全（JWT 资源服务器/权限切面/吊销检查）、Web、幂等
│                             —— 不含 Kafka；原 consumer/ 包与 outbox/ 包迁入 common-kafka（见 5.4）
├─ common-kafka/             （新）Kafka 消费模板 + Outbox（发布、中继）——原 common-core 的 consumer/、outbox/ 包整体迁入
├─ treasury-events/          事件契约（纯 Java）；包名由 `com.bankace.treasury.events` 改为 `com.bankace.contracts.treasury`，
│                             使其成为 Modulith 的顶层共享模块（设计方决定，见 §9）
├─ iam/
│  ├─ iam-domain/  iam-application/  iam-infra/
├─ treasury/
│  ├─ treasury-domain/  treasury-application/  treasury-infra/  treasury-infra-kafka/
├─ compliance/
│  ├─ compliance-domain/  compliance-application/  compliance-infra/  compliance-infra-kafka/
├─ apps/
│  ├─ bankace-monolith/      单体启动模块：依赖所有 *-infra（不含 *-infra-kafka）
│  ├─ app-iam/               微服务启动模块：iam-infra + Nacos
│  ├─ app-treasury/          treasury-infra + treasury-infra-kafka + Nacos
│  └─ app-compliance/        compliance-infra + compliance-infra-kafka + Nacos
├─ gateway/                  不变，只在微服务形态使用
└─ e2e-tests/                不变（基址可配），两种形态各跑一遍
```

- 原 `service-iam`、`service-treasury`、`service-compliance` 目录拆为上述 `iam/`、`treasury/`、`compliance/`，旧模块删除。
- **bootstrap 层 = `apps/*`**。分层规范里每个服务一个 `*-bootstrap`；但单体要装配所有服务，控制器不能放在某个服务的 bootstrap 里。所以控制器等入站适配器放在 `*-infra`（`infra.web` 包），`apps/*` 只有主类与配置。这是对分层规范 §6 的修订。
- **形态按 classpath 选择，不用 `app.topology` 开关**：单体不依赖任何 `*-infra-kafka`，分布式技术根本不在 classpath 上。这是对分层规范 §3.2–3.4 的修订。以后出现跨服务同步调用（目前没有）时，本地适配器放 `*-infra`，远程（Feign）适配器放 `*-infra-remote`，后者用 `@Primary` 或前者用 `@ConditionalOnMissingBean` 让 classpath 决定装配。
- 每个服务的 `pom` 依赖方向：domain ← application ← infra ← infra-kafka；apps 只依赖 infra/infra-kafka。

### 5.2 四层职责与依赖规则

| 层 | 内容 | 允许依赖 |
|---|---|---|
| domain | 实体、值对象、领域服务、领域事件（纯 Java，无注解） | `java..`、本服务 domain、`com.bankace.common.money..`、`com.bankace.common.error..`（`BusinessException`/`ErrorCode` 需改为无框架依赖）、事件契约模块 |
| application | 用例（`@Service`）、入站/出站端口接口、命令/视图 DTO | domain；Spring Core（`@Service`、`@Transactional`、`ApplicationEventPublisher`）；`com.bankace.common.security`（`CurrentUser`、`@RequirePermission`）；`com.bankace.common.idempotency` |
| infra | 出站适配器（JPA 仓储实现、JPA 实体、映射）、入站适配器（`infra.web` 控制器、`infra.event` 进程内监听器）、本服务 Spring 配置 | application、domain、Spring Data JPA、Spring Web、Modulith 核心 |
| infra-kafka | Kafka 监听器、写 Outbox 的事务监听器 | infra、common-kafka、spring-kafka |

ArchUnit（每个服务一份 `LayeredArchitectureTest`，放在 infra 的测试里）强制：
- domain 不得依赖 `org.springframework..`、`jakarta.persistence..`、`org.apache.kafka..`、`feign..`、`com.alibaba..`；
- application 不得依赖 `org.springframework.cloud..`、`org.springframework.kafka..`、`org.springframework.data..`、`jakarta.persistence..`、`org.springframework.web..`；
- 任何层不得依赖其它服务的 domain/application/infra（只能经事件契约模块）。

Spring Modulith 的 `ApplicationModules.of(BankaceMonolithApplication.class).verify()` 放在单体模块的测试里：模块 = `com.bankace.iam`、`com.bankace.treasury`、`com.bankace.compliance`；`com.bankace.common` 与 `com.bankace.contracts` 声明为共享模块。

### 5.3 领域层与 JPA

按分层规范，domain 为纯 Java：
- **领域对象**（如 `Deal`、`Alert`、`MonitoringRule`）在 domain，不带 JPA 注解，状态机与业务规则写在领域对象和领域服务里（例：告警状态转换、规则评估、限额校验、记账分录生成）。
- **JPA 实体**在 `infra.persistence`，由仓储适配器在实体与领域对象之间映射。
- 出站端口（如 `DealRepository`、`AlertRepository`）定义在 application，按用例需要的操作命名（不暴露 Spring Data 方法）。
- 原生 SQL（advisory 锁、`insertIgnore`、编号生成、聚合查询）全部在仓储适配器里。
- 乐观锁 `@Version` 在实体上；领域对象携带 `version` 字段以便映射回写。

> 用户已确认：严格分离，按分层规范执行（持久化相关类数量大致翻倍，接受）。

### 5.4 跨上下文事件：Spring Modulith

现状：Treasury 在成交事务内写 `outbox_event`，`OutboxRelay` 发 Kafka；合规 `DealBookedListener` 消费，`IdempotentHandler.handleOnce` 幂等。改造后：

**发布端（业务代码两种形态相同）**
- 用例在事务内用 `ApplicationEventPublisher` 发布事件，不知道事件后面走进程内还是 Kafka。
- 进程内投递用 Modulith：有 `@ApplicationModuleListener` 监听者时，事件发布登记表（`event_publication`，JPA 或 JDBC 实现择一）与业务写入同事务落库。
- Kafka 外发**不用** Modulith 外发，仍走现有 Outbox（用户确认，方案 B）：见下文"微服务形态的投递"。
- 发布的对象是**具体（非泛型）的信封类型**，每种对外事件一个，例如 `DealBookedEnvelope(eventId, eventType, occurredAt, traceId, DealBooked payload)`，放在事件契约模块。理由：
  - `eventId` 在发布时生成并随登记表持久化，重投时不变，消费端幂等才成立；
  - 登记表按事件类名反序列化，泛型 `EventEnvelope<T>` 会丢 payload 类型。
- 信封序列化后的 JSON 字段与现有 `EventEnvelope` 一致，保证 Kafka 线上格式、DLT 回灌、`EnvelopeReader` 均兼容。

**单体形态的投递**
- 合规的 `infra.event` 包中有 `@ApplicationModuleListener`（提交后、异步、新事务）监听 `DealBookedEnvelope`，调用与 Kafka 监听器相同的入站用例 `IngestDealUseCase`。
- 该监听器在微服务形态下也在 classpath 上，但不会收到进程内事件，无副作用。
- 失败处理与微服务对齐：
  - 非法事件（`InvalidEventException`）：写入合规 schema 的 `dead_letter_event` 表（原始信封 JSON、异常、时间）并打 ERROR，本次发布标记完成。
  - 基础设施故障（复用第二步的 `InfraFailures` 分类）：监听器抛出，发布保持未完成；定时任务按指数退避（上限 60s）重投未完成发布，不设上限。
  - 业务异常：有限重试（与微服务的退避预算一致）后按非法事件处理。
- 启动时重投未完成发布（`republish-outstanding-events-on-restart`）。

**微服务形态的投递**
- `treasury-infra-kafka` 中有一个 `@TransactionalEventListener(phase = BEFORE_COMMIT)` 监听对外信封类型，在**成交事务提交前、同一事务内**调用 `OutboxPublisher` 写 `outbox_event`；之后由现有 `OutboxRelay` 发到 `bankace.treasury.deal.v1`。
- 现有 Outbox 的全部保证原样保留：同 topic + key 严格按 seq 保序（队头阻塞）、多实例 advisory 锁单发、超过最大次数标 FAILED 并阻塞同 key 后续行、消息头 `eventType` / `eventId` / `traceId`、key = dealNo。`OutboxIntegrationTest` 全部保留（随 Outbox 迁入 common-kafka）。
- 单体不依赖 `treasury-infra-kafka`，所以单体里没有这个监听器，也不写 `outbox_event`。
- 不引入 `spring-modulith-events-kafka`。
- 合规的 Kafka 监听器（原 `DealBookedListener`）移到 `compliance-infra-kafka`，仍用 common-kafka 的消费模板（死信、无限重试、TraceId 拦截），调用同一个 `IngestDealUseCase`。
- `DealSubmitted`、`DealRejected` 同样处理（单体中暂无监听者）。

**两种形态的语义对照**

| 情况 | 微服务 | 单体 |
|---|---|---|
| 重复事件 | `processed_event` 去重 | 同左 |
| 乱序 / 并发 | 按主体 advisory 锁串行 | 同左（异步监听器并发执行） |
| 非法载荷 | 进 DLT | 进 `dead_letter_event` 表 |
| 基础设施故障 | 无限重试，分区阻塞，lag 报警 | 发布保持未完成，定时重投 |
| 发布端崩溃 | Outbox 行与成交同事务，中继重启后续发 | 登记表未完成项重启后补发 |
| 同一成交的事件顺序 | 同 key 严格保序 | 不保证（监听者须容忍乱序） |

**保留**：Outbox 代码、`outbox_event` 表迁移、`bankace.outbox.*` 配置随 common-kafka 保留，只在微服务形态的 treasury 中启用。`outbox_event` 表只在 treasury schema 建（由 treasury-infra-kafka 的 Flyway 位置提供），单体中不建。

### 5.5 数据：按模块分 schema

- 每个服务的表放在自己的 schema：`iam`、`treasury`、`compliance`。`processed_event` 放各自服务的 schema（单体中每个模块一份）。
- Modulith 登记表 `event_publication` 在一个应用里只能有一张，发布方写、监听方完成时更新同一行，所以放在独立的 `platform` schema，由单独的 `platform` Flyway 实例建表；两种形态都有这个 schema（微服务每个库各一份）。它是 Modulith 的基础设施表，不受下面"禁止跨 schema"规则约束（设计方决定，见 §9）。
  - 微服务：各自一个库（现有 `iam_db`、`treasury_db`、`compliance_db`），库内一个同名 schema。
  - 单体：一个库 `bankace_db`，三个 schema。
- JPA 实体用 `@Table(schema = "...")`；原生 SQL 显式带 schema。`IdempotentHandler` 与 `dead_letter_event` 相关 SQL 需能按模块定位 schema（实现可用构造参数或按消费者名映射，留给实施）。
- Flyway：关闭 Boot 默认的单实例 Flyway，改由 common-core 按 `bankace.modules.<名称>.schema / locations` 为每个模块各建一个 Flyway 实例（各自的 `flyway_schema_history`）。现有迁移脚本内容不变（DDL 未带 schema，由 Flyway 的 `defaultSchema` 决定落点）。
- 禁止跨 schema 外键与跨 schema 查询。
- 开发库重建：现有数据都在 `public` schema，改造后执行一次重置（脚本给出），不做数据迁移（无生产数据）。

### 5.6 单体装配

- 主类 `com.bankace.BankaceMonolithApplication`，端口 8080（与网关相同，所以同一台机器上两种形态不能同时启动）。
- 路径前缀：按控制器所在包自动加前缀（`com.bankace.iam` → `/api/iam`，`treasury` → `/api/treasury`，`compliance` → `/api/compliance`），与网关 `StripPrefix=2` 的效果一致。
- 安全：一条 SecurityFilterChain；各模块的公开路径（登录、JWKS、健康检查）带前缀后合并。JWT 验签用 IAM 本进程的公钥（不走 HTTP 取 JWKS 的方式由实施决定，但必须不依赖网关）。
- 配置：单体不连 Nacos，配置写在 `apps/bankace-monolith` 的 `application.yml`；与 Nacos 中各服务配置的同名项必须取值一致（由双形态 e2e 兜底）。
- 依赖：PostgreSQL + Redis（吊销检查、refresh token、登录失败计数照旧需要 Redis）。

### 5.7 构建与运行

- 根 pom 两个 profile：
  - `-Pmonolith`：构建 common、契约、各服务的 domain/application/infra 与 `apps/bankace-monolith`。
  - `-Pmicroservices`：上面全部 + 各 `*-infra-kafka`、`apps/app-*`、`gateway`。
  - 默认（不带 profile）构建全部，CI 用。
- 脚本：
  - `scripts/run-local.sh`：微服务形态（沿用，改为启动 `apps/app-*`）。
  - `scripts/run-monolith.sh`、`stop-monolith.sh`（新）：只起 postgres + redis，再启动单体。
  - 数据重置脚本适配两种形态的库。
- infra：postgres 初始化新增 `bankace_db`（三个 schema）。

### 5.8 测试与验收

- domain：纯 JUnit 单测（不起 Spring、不连库），现有规则边界测试、状态机测试迁到这里。
- application：用例测试，出站端口用内存假实现。
- infra：Testcontainers 集成测试（仓储映射、原生 SQL、控制器、进程内监听器的失败语义），沿用现有 IT 的覆盖面。
- infra-kafka：沿用 Kafka 相关 IT（DLT、无限重试、乱序并发）。
- 单体模块：Modulith `verify()`；进程内事件端到端（成交 → 合规告警）IT；单体失败语义 IT（非法事件进 `dead_letter_event`、基础设施故障后补投）。
- e2e：`FxCase1E2ETest` 对两种形态各跑两轮，全部通过。现有第 3、7 步直接订阅 Kafka 断言 DealBooked 消息，单体没有 Kafka：这两步只在系统属性 `e2e.kafka`（broker 地址）非空时执行，微服务形态的运行脚本传入，单体不传；业务断言（登录、下单、审批、记账、合规告警处置）两种形态完全相同，事件送达由合规告警证明。测试里按形态跳过基础设施断言不算违反反目标（反目标针对业务代码）。（设计方决定，见 §9）
- **行为基准**：改造前 232 个测试覆盖的每一条行为，改造后仍有测试覆盖（测试可以搬家、可以拆分，不能删掉不补）。实施报告需给出新旧测试对照。

### 5.9 实施顺序（每一步结束全绿）

1. 准备：新分支，合入 main 上的分层规范与样板；引入 Modulith BOM；common-core 拆出 common-kafka；按模块 schema 的 Flyway 机制。
2. IAM 四层化（最小、无事件），建立 ArchUnit 规则与 `apps/app-iam`。
3. 合规四层化（领域规则纯化），监听器拆成进程内与 Kafka 两个入口。
4. Treasury 四层化（最大）。
5. 事件切换：信封类型、Modulith 进程内投递与登记表、BEFORE_COMMIT 写 Outbox 的 Kafka 适配、单体失败语义。
6. 单体装配：`apps/bankace-monolith`、路径前缀、安全合并、Modulith verify。
7. 脚本、infra、README、双形态 e2e；修订分层规范（§5.1 提到的两处 + §5.4 事件写法 + §4 事务规则）。

## 6. 事务规则（对分层规范 §4 的修订）

- 同一限界上下文内部可以一个事务强一致（例：Treasury 的成交 + 限额 + 记账 + 清算）。
- 跨上下文只能通过事件（提交后异步）协作，两种形态都一样。
- 以后若出现跨上下文同步调用（端口），单体里也不得依赖调用方事务回滚；端口必须设计成可补偿（`reverse`）且幂等。

## 7. 留给实施的决定

- Modulith 登记表用 JPA 还是 JDBC 实现；完成模式（删除或归档）。
- 定时重投的具体间隔与实现（Modulith `IncompleteEventPublications` 或自写调度）。
- 领域对象与 JPA 实体之间的映射方式（手写或 MapStruct）。
- 单体 JWT 验签取公钥的方式。
- `IdempotentHandler` 按模块定位 schema 的方式。
- 每个服务内部的包划分细节，只要满足 §5.2 的依赖规则。

## 8. 已确认的决定

1. 领域对象与 JPA 实体严格分离（用户确认，2026-12-07）。
2. Kafka 外发保留现有 Outbox，Modulith 只做进程内投递（用户确认，方案 B，2026-12-07）。

## 9. 设计方的决定（可在评审时推翻）

- 事件契约包移到 `com.bankace.contracts.treasury`（Modulith 共享模块只能是顶层包）。Kafka 线上 JSON 不含类名，不受影响。
- `event_publication` 放独立的 `platform` schema（见 §5.5）。
- e2e 的 Kafka 断言按 `e2e.kafka` 属性开关（见 §5.8）。
