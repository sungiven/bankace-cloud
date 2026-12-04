# BankAce Cloud —— Spring Cloud 微服务实现

本仓库是 **BankAce 银行智能应用平台** 的 Java / Spring Cloud 微服务实现，**独立项目，不与任何 Python 代码混用**。
设计依据见 `docs/`（架构设计、功能与业务逻辑详解、微服务架构 PPT、RFP 逐条对照表）。

## 技术栈
* Java 21 + Spring Boot 3.x + Spring Cloud
* 服务治理：Spring Cloud Gateway（网关）、Nacos（注册发现 + 配置中心）、OpenFeign（服务间调用）、Resilience4j（熔断限流）
* 数据：PostgreSQL（DB-per-service）、Redis（缓存/会话）、Kafka（领域事件 + Transactional Outbox）
* 分布式事务：成交联动用 Saga + 补偿冲正 + Outbox；Treasury+会计+清算内部保持同事务
* 构建：Maven 多模块，统一用 `./mvnw`
* 基础设施：`infra/` 下 docker-compose 起 Nacos / Kafka / Redis / PostgreSQL

## 约定
* 端口：网关 8080；各服务 8081+ 顺延（与其它项目的 5170/5173 错开，避免冲突）
* 没有特殊说明优先用中文回答
* 任何改动前先读 `docs/架构设计.md` 对齐限界上下文与一致性边界
* 落地按 `docs/架构设计.md` 的演进顺序逐服务推进，不要一次性全起

## 工程骨架（目标形态）
```
bankace-cloud/
├─ infra/            docker-compose: nacos, kafka, redis, postgres
├─ common-core/      共享：DTO、领域事件、错误码、鉴权上下文
├─ gateway/          Spring Cloud Gateway
├─ service-iam/      身份认证与权限矩阵
├─ service-treasury/ 成交服务群（Treasury+会计+清算，内部同事务）
├─ service-wealth/   财富管理
├─ service-compliance/  合规（订阅成交事件做监控）
├─ service-fatca/    FATCA/CRS
├─ service-reporting/   报表/MIS（读副本）
├─ service-workflow/ 工作流/审批
├─ service-integration/ SWIFT/FIX/核心银行集成网关
└─ service-marketdata/  行情
```
**第一步最小闭环**：`infra(compose) + common-core + gateway + service-iam + service-treasury`，
跑通「登录 → 网关 → 成交服务下单 → 发 Kafka 事件」后，再按架构文档逐个加服务。
