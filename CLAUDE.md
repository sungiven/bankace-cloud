# BankAce Cloud —— Spring Cloud 微服务实现

本仓库是 **BankAce 银行智能应用平台** 的 Java / Spring Cloud 微服务实现，**独立项目，不与任何 Python 代码混用**。
设计依据见 `docs/`（架构设计、功能与业务逻辑详解、微服务架构 PPT、RFP 逐条对照表）。
同一份业务代码可装配为**微服务**或**模块化单体**两种形态（见下文「两种形态」）。

## 技术栈
* Java 21 + Spring Boot 3.x + Spring Cloud
* 服务治理：Spring Cloud Gateway（网关）、Nacos（注册发现 + 配置中心）、OpenFeign（服务间调用）、Resilience4j（熔断限流）
* 单体形态：Spring Modulith 1.4（模块边界校验 + 进程内事件投递，事件登记表 `platform.event_publication`）
* 架构守护：ArchUnit（`common-archtest` 的分层规则，各上下文 `LayeredArchitectureTest`）
* 数据：PostgreSQL（DB-per-service）、Redis（缓存/会话）、Kafka（领域事件 + Transactional Outbox）
* 分布式事务：成交联动用 Saga + 补偿冲正 + Outbox；Treasury+会计+清算内部保持同事务
* 构建：Maven 多模块，统一用 `./mvnw`
* 基础设施：`infra/` 下 docker-compose 起 Nacos / Kafka / Redis / PostgreSQL

## 约定
* 端口：网关 8080；各服务 8081+ 顺延（与其它项目的 5170/5173 错开，避免冲突）；单体也占 8080
* 没有特殊说明优先用中文回答
* 任何改动前先读 `docs/架构设计.md` 对齐限界上下文与一致性边界
* 落地按 `docs/架构设计.md` 的演进顺序逐服务推进，不要一次性全起

## 分层规则
* 四层（domain ← application ← infra ← infra-kafka）与双形态复用规范见 `docs/业务代码分层与可演进规范.md`；
  设计依据见 `docs/superpowers/specs/2026-12-07-hexagonal-dual-topology-design.md`。
* domain 纯 Java；application 只有用例 + 端口；infra 放适配器；Kafka 相关只进 `*-infra-kafka`（仅微服务依赖）。
* 上下文之间只经事件协作（契约在 `treasury-events` 等事件模块），不互相依赖实现模块。

## 两种形态
* 形态由 **classpath** 决定（不用开关）：启动模块依赖 `*-infra-kafka` 即走 Outbox + Kafka，单体不依赖它、走 Modulith 进程内投递。
* 构建 profile：`-Pmonolith`（`apps/bankace-monolith`）/ `-Pmicroservices`（`apps/app-*` + `gateway`）；默认构建包含全部模块。
* 运行：`scripts/run-local.sh`（微服务 + 网关）与 `scripts/run-monolith.sh`（单体）**互斥**，都占 8080，切换前先执行对应的 stop 脚本。
* 数据库分开：微服务为 `iam_db` / `treasury_db` / `compliance_db`，单体为 `bankace_db`（按 schema 分模块）。
* 两种形态跑同一套 `e2e-tests`（profile `e2e`，只经 8080 访问）。

## 工程骨架（当前形态）
```
bankace-cloud/
├─ infra/              docker-compose: nacos, kafka, redis, postgres；JWT 密钥、Nacos 配置
├─ scripts/            run-local / run-monolith / stop-* / reset-* 脚本（lib/ 为公共脚本库）
├─ common-core/        共享：错误码、鉴权上下文、事件信封、幂等、按模块 Flyway
├─ common-kafka/       仅微服务：Outbox、Kafka 消费者错误处理与 traceId
├─ common-archtest/    ArchUnit 分层规则
├─ treasury-events/    成交事件契约（com.bankace.contracts.treasury）
├─ iam/                iam-domain / iam-application / iam-infra
├─ treasury/           treasury-domain / treasury-application / treasury-infra / treasury-infra-kafka
├─ compliance/         compliance-domain / compliance-application / compliance-infra / compliance-infra-kafka
├─ apps/               app-iam(8081) / app-treasury(8082) / app-compliance(8083) / bankace-monolith(8080)
├─ gateway/            Spring Cloud Gateway（仅微服务）
├─ e2e-tests/          端到端验收（profile e2e，两种形态共用）
│
│  规划中（尚未实现）：
├─ wealth/             财富管理
├─ fatca/              FATCA/CRS
├─ reporting/          报表/MIS（读副本）
├─ workflow/           工作流/审批
├─ integration/        SWIFT/FIX/核心银行集成网关
└─ marketdata/         行情
```

## 当前进度与新增服务规则
已落地：infra + common-* + gateway + IAM + Treasury + Compliance，两种形态均跑通「登录 → 下单/批准 → 成交事件 → 合规监控」。
新增服务时：
* 按四层布局建 `<svc>/<svc>-{domain,application,infra[,infra-kafka]}`，启动模块放 `apps/app-<svc>`；
* **同时接入两种形态**：加入 `apps/bankace-monolith` 的依赖与 Modulith 模块校验，以及微服务的 `apps/app-<svc>`、网关路由、Nacos 配置；
* 补 `LayeredArchitectureTest`（含层非空断言），并按 `docs/架构设计.md` 的演进顺序逐个推进。
