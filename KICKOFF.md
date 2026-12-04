# 新会话起手说明（Kickoff）

在本目录（`/home/sklf/claude-workspace/bankace-cloud`）启动一个**全新的 Claude Code 会话**：

```bash
cd /home/sklf/claude-workspace/bankace-cloud
claude
```

把下面这段作为新会话的**第一条消息**粘贴进去：

---

读 `docs/架构设计.md` 和 `docs/AIFC功能与业务逻辑详解.md`（必要时看 `docs/AIFC-RFP逐条对照表.md` 和微服务架构 PPT）。
我要用 **Spring Cloud** 从零搭一个微服务 demo 实现这套架构，技术栈与约定见 `CLAUDE.md`。

请先用 **brainstorming** 跟我确认范围：
1. 第一步最小闭环先做哪几个服务（我倾向 infra + common-core + gateway + service-iam + service-treasury）；
2. 基础设施（Nacos/Kafka/Redis/PostgreSQL）用 docker-compose 怎么起；
3. 成交联动的 Saga / Outbox 第一版做到什么程度。

确认后再用 **writing-plans** 出实施计划，然后按计划逐任务落地。

---

## 备忘
* 本项目与 `../aifm-ifrs`（Python/SvelteKit 原型）完全独立，仅把其 `docs/aifc-demo/` 的设计文档作为需求输入拷了过来。
* 记忆与会话上下文按目录隔离，新会话不会读到 aifm-ifrs 的历史。
* 如需远程仓库：`gh repo create bankace-cloud --private --source=. --remote=origin`（按需）。
