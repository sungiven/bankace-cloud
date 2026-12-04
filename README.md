# BankAce Cloud

BankAce 银行智能应用平台的 **Spring Cloud 微服务实现**（Java 21 / Spring Boot 3 / Spring Cloud）。

> 独立项目，与原型仓库 `aifm-ifrs`（Python + SvelteKit）解耦，仅复用其设计文档作为需求输入。

## 目录
- `docs/` — 架构设计、功能与业务逻辑详解、微服务架构 PPT、RFP 逐条对照表（需求与架构依据）
- `CLAUDE.md` — 项目级开发约定（技术栈、端口、构建、工程骨架）
- `KICKOFF.md` — 新会话起手说明与第一条消息模板

## 快速开始
见 `KICKOFF.md`。落地从最小闭环起步：`infra + common-core + gateway + service-iam + service-treasury`。

## 架构概览
微服务按限界上下文拆分、DB-per-service、Kafka 事件驱动；成交联动用 Saga + Outbox，核心强一致链内部保持同事务。详见 `docs/架构设计.md`。

## 开发账号
service-iam 种子用户（chenming / liuyang / lina / zhaomin / demo_biz；zhouli 为停用账号）的初始密码由
`infra/nacos/config/service-iam.yaml` 的 `bankace.iam.initial-password` 注入（开发值 `Bankace@2026`），
种子迁移中只存空哈希，由 `DevPasswordInitializer` 在启动时写入 BCrypt 哈希。
