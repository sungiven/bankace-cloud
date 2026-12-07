# 新会话起手说明（Kickoff）

在本目录（`/home/sklf/claude-workspace/bankace-cloud`）启动一个**全新的 Claude Code 会话**：

```bash
cd /home/sklf/claude-workspace/bankace-cloud
claude
```

把下面这段作为新会话的**第一条消息**粘贴进去：

---

读 `CLAUDE.md`、`docs/架构设计.md`、`docs/业务代码分层与可演进规范.md` 和 `README.md`
（需求细节见 `docs/AIFC功能与业务逻辑详解.md`，必要时看 `docs/AIFC-RFP逐条对照表.md` 和微服务架构 PPT）。

当前状态：
* 已完成：最小闭环（IAM + Treasury + 网关 + Outbox/Kafka）、合规监控（Compliance 订阅成交事件）、
  六边形四层化 + 单体/微服务双形态（`apps/bankace-monolith` 与 `apps/app-*` + gateway，同一份业务代码，同一套 e2e）。
* 开发方式：**单体优先**——先在单体里把业务做对，两种形态都必须能跑；
  新服务按 `<svc>/<svc>-{domain,application,infra[,infra-kafka]}` 四层落地，并同时接入单体与 `apps/app-<svc>`。

请先用 **brainstorming** 跟我确认下一步：
1. 按 `docs/架构设计.md` 的演进顺序，下一个服务做哪个、范围到哪；
2. 它与现有上下文的交互（只经事件或契约，不跨上下文共享事务）；
3. 两种形态下各自的验证方式（模块测试 + 双形态 e2e）。

确认后再用 **writing-plans** 出实施计划，然后按计划逐任务落地。

---

## 备忘
* 本项目与 `../aifm-ifrs`（Python/SvelteKit 原型）完全独立，仅把其 `docs/aifc-demo/` 的设计文档作为需求输入拷了过来。
* 记忆与会话上下文按目录隔离，新会话不会读到 aifm-ifrs 的历史。
* 如需远程仓库：`gh repo create bankace-cloud --private --source=. --remote=origin`（按需）。
