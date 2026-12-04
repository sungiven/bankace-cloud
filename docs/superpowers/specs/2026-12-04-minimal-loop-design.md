# BankAce Cloud · 第一步最小闭环 设计文档

> 日期：2026-12-04 · 状态：待审批
> 需求来源：`docs/架构设计.md`、`docs/AIFC功能与业务逻辑详解.md`（下称《详解》）
> 约定来源：`CLAUDE.md`

---

## 1. 意图与动机

`docs/` 中的 AIFC Demo 是**需求来源，不是目标**。目标是据此做出一套**完整、可长期演进的生产级系统**，分步骤实现：先做最小闭环，再按 `docs/架构设计.md` 的演进顺序逐个加服务。

因此第一步的衡量标准是「**后续服务能照着这个模式继续建**」——工程骨架、鉴权模式、事件/Outbox 模式、数据与一致性边界都要是正式做法；业务规则按《详解》做真，不做假数据捷径。

第一步要跑通的链路：

```
登录(IAM 签发 JWT) → 网关(验签/路由) → Treasury 取价 → 经办提交 → 复核批准
  → 同一本地事务：分录 / 头寸 / 四级限额 / Nostro / MT300 / 合同回填 / Outbox
  → Outbox 转发器 → Kafka `DealBooked`
```

## 2. 目标 / 非目标 / 反目标

### 目标
1. `infra/docker-compose.yml` 一键起 Nacos、Kafka(KRaft)、Kafka UI、Redis、PostgreSQL。
2. Maven 多模块骨架 + `./mvnw`，Java 21，所有服务注册到 Nacos、配置走 Nacos。
3. `service-iam`：登录、JWT(RS256) 签发、JWKS、权限矩阵（角色×模块×级别）、登出吊销、登录日志。
4. `gateway`：路由、JWT 验签、吊销黑名单检查、登录限流、熔断。
5. `service-treasury`：FX **即期** 成交全链（定价→报价锁价→成交前检查→经办-复核→成交联动同事务级联），带可下钻查询接口。
6. `common-core`：事件信封、错误码、鉴权上下文、Outbox 组件、消费方幂等约定。
7. 验收：用《详解》案例 1（FX-2026-1248 那笔）的确切数字做端到端测试，经网关跑通并在 Kafka 看到 `DealBooked`。

### 非目标（本步不做，后续步骤做）
- 其它服务：wealth / compliance / fatca / reporting / workflow / integration / marketdata。
- 其它产品：远期/掉期、货币市场、权益、固收（本步数据模型不阻碍它们后加）。
- 清算下游：MT300 发送、来报匹配、pacs/camt 付款报文、轧差（本步 MT300 只生成，状态「待发送」）。
- **Saga 与补偿冲正**：本步不存在跨服务写操作，见 §5.3。
- 前端门户、BFF、K8s 部署、完整可观测栈（本步只要 Actuator 健康检查）。
- 名单筛查：复核视图中的「筛查结论」字段本步固定为 `NOT_PERFORMED`，待 compliance 服务接入。

### 反目标（技术上能跑但算失败）
- 为了「微服务」把 Treasury/会计/清算/限额 的强一致成交链拆成跨服务调用。
- 业务数字靠硬编码或种子"凑"出来，而不是由规则算出来（验收数字必须是计算结果）。
- 下游只信网关、服务自身不校验身份（服务必须能独立验签）。
- 引入后续服务无法复用的一次性写法（Outbox、事件信封、鉴权必须是 common 组件）。

## 3. 约束

- Java 21（项目 `.sdkmanrc` 已固定 `21.0.13.1.2-amzn`），Spring Boot 3.x + Spring Cloud + Spring Cloud Alibaba（Nacos），三者版本须相互兼容，由实施计划核实后固定在父 POM 的 BOM 中。
- 构建统一 `./mvnw`（Maven Wrapper）。
- 端口：gateway 8080、service-iam 8081、service-treasury 8082；后续服务 8083 起顺延。
- 宿主机已占用 5432（本机 Postgres）、6379（本机 Redis），容器端口错开：

| 组件 | 宿主机端口 | 说明 |
|---|---|---|
| PostgreSQL 16 | 15432 | 单实例，每服务独立库：`iam_db`、`treasury_db`（DB-per-service），各自独立账号 |
| Redis 7 | 16379 | |
| Nacos 2.x 单机 | 8848 / 9848 | 内嵌存储；命名空间 `dev` |
| Kafka KRaft 单节点 | 9092 | |
| Kafka UI | 8090 | 观察事件 |

- 当前 Claude Code 会话的 shell 不在 docker 组，执行 docker 命令需 `sg docker -c '...'`（重启会话后可去掉）；Testcontainers 同理。
- 统一业务日：配置项 `bankace.business-date=2026-11-11`（日历服务出现前由 Treasury 读配置）；本位币 USD。

## 4. 方案取舍（Approaches）

### 4.1 基础设施
| 方案 | 结论 |
|---|---|
| **A. 安装 Docker，compose 一键起全部** | ✅ 采用（用户选定）：可复现、与 CLAUDE.md 一致 |
| B. 复用本机 PG/Redis + 本地二进制 Nacos/Kafka | 否：环境与本机耦合 |
| C. 暂不用 Nacos，静态路由 | 否：偏离技术栈约定，后续还要补 |

### 4.2 成交联动一致性
| 方案 | 结论 |
|---|---|
| **A. Treasury 内部模块化，批准在一个本地事务内完成全部级联，提交后经 Outbox 发事件** | ✅ 采用（用户认可）：匹配「成交即入账、GL 可下钻」，与 `架构设计.md §四` 结论一致 |
| B. 会计/清算/限额拆成独立服务，Saga 编排 + 补偿冲正 | 否：本步没有必须跨服务的写，引入分布式事务只增加失败面 |

### 4.3 Outbox 投递
| 方案 | 结论 |
|---|---|
| **A. 自建 `outbox_event` 表 + 轮询转发器（`FOR UPDATE SKIP LOCKED`）** | ✅ 采用（用户选定）：透明、易测、可做成 common 组件被所有服务复用 |
| B. Debezium CDC | 否：需额外运维 Kafka Connect，第一版不值 |
| C. Spring Modulith 事件外发 | 否：面向单体，跨服务信封/幂等约定不如自建清晰 |

### 4.4 鉴权
| 方案 | 结论 |
|---|---|
| **A. IAM 签发 RS256 JWT + 暴露 JWKS；网关验签，各服务作为资源服务器也独立验签** | ✅ 采用（用户选定）：无状态、标准，权限矩阵直接映射授权 |
| B. Spring Authorization Server 全套 OAuth2 | 否：本步无第三方客户端，复杂度过高；将来可从 A 平滑升级 |
| C. Redis 会话令牌 | 否：每请求查 Redis、服务无法独立校验 |

## 5. 设计

### 5.1 工程结构

```
bankace-cloud/
├─ pom.xml                 父 POM：版本 BOM、插件、Java 21
├─ .mvn/ mvnw              Maven Wrapper
├─ infra/
│  ├─ docker-compose.yml
│  ├─ postgres/init/       建库建账号脚本（iam_db, treasury_db）
│  └─ nacos/               各服务 Nacos 配置文件（dataId 模板）+ 导入脚本
├─ common-core/            纯库（非 Spring Boot 应用）
├─ gateway/                :8080
├─ service-iam/            :8081
└─ service-treasury/       :8082
```

- 每个服务库表由 **Flyway** 管理，参考/种子数据也走 Flyway 迁移（区分 schema 迁移与 seed 迁移）。
- 服务配置：`bootstrap` 级只放 Nacos 地址；数据源、Kafka、JWT 等放 Nacos（`infra/nacos/` 保存源文件，可一键导入），本地可用 profile 覆盖。

### 5.2 common-core

| 组件 | 内容 |
|---|---|
| 错误码与统一响应 | 业务异常 → 统一错误体 `{code, message, details, traceId}`；错误码按域分段（IAM-xxxx、TRE-xxxx） |
| 鉴权上下文 | 从 JWT 解析出 `CurrentUser{userId, username, roles, permissions: Map<Module, Level>}`；提供 `@RequirePermission(module, level)` 注解与切面；资源服务器公共配置（JWKS 验签 + 吊销检查） |
| 事件信封 | `EventEnvelope{eventId(UUID), eventType, eventVersion, aggregateType, aggregateId, occurredAt, producer, traceId, payload}`；JSON 序列化 |
| Outbox 组件 | `OutboxPublisher.publish(envelope, topic, key)`：**必须在调用方事务内**写 `outbox_event` 行；`OutboxRelay`：定时批量 `SELECT … FOR UPDATE SKIP LOCKED`，发 Kafka（key=聚合 id，保证同一成交有序），ack 后标记 `SENT`，失败递增重试次数、指数退避，超过上限标 `FAILED` 并告警日志；表结构由各服务 Flyway 自带（common 提供 DDL 模板） |
| 消费方幂等约定 | `processed_event(consumer, event_id)` 唯一约束 + `IdempotentHandler` 辅助类：同一事务内先插去重记录再处理业务，重复事件直接跳过。本步无消费服务，组件以测试覆盖，供 compliance 等后续服务使用 |

投递语义：**至少一次（at-least-once）**；消费方以 `eventId` 去重达成效果上的恰好一次。

### 5.3 一致性与事件

- 强一致（同一本地事务）：成交批准 → 限额占用、分录、头寸、Nostro、MT300、合同回填、成交状态变更、审计轨迹、**Outbox 写入**。任一步失败整体回滚，成交保持「待复核」并返回原因。
- 最终一致（事件）：提交后由 Relay 投递 `DealBooked`。
- 事件：Topic `bankace.treasury.deal.v1`，key = dealNo，`eventType = DealBooked`。payload 至少包含：dealNo、产品、方向、币种对、名义、客户价、对价、点差收入、美元等值、对手、起息日、交易簿、合同号、经办人、复核人、批准时间、生成的分录行数、MT300 参考号。
- 本步同时发出 `DealSubmitted`、`DealRejected` 两个事件（同 topic，同信封），便于后续工作台待办/合规订阅；它们同样走 Outbox。
- **Saga 何时引入**：当第一个跨服务写操作出现时（例如后续财富下单需要调用核心银行扣款，或清算下游接入 integration 服务后的发送/回执），按「编排式 Saga + 补偿 + Outbox」实现，并沉淀到 common。成交链内部不会引入 Saga。

### 5.4 service-iam（:8081，库 `iam_db`）

**数据**：用户（工号、姓名、账号、BCrypt 密码、部门、状态 启用/停用）、角色、用户-角色、权限矩阵 `role_permission(role, module, level)`；level ∈ `NONE < VIEW < OPERATE < APPROVE < ADMIN`（有序，高级别包含低级别）；module 本步枚举全部 7 个业务模块（TREASURY、WEALTH、COMPLIANCE、FATCA、WORKFLOW、REPORTS、SYSTEM），为后续服务预置；登录日志（时间、账号、IP、UA、结果、失败原因）。

**种子**（取自《详解》8.1，补一个可用的复核人）：
- 角色：交易员（TREASURY=OPERATE）、风控经理（TREASURY=APPROVE、REPORTS=OPERATE）、合规专员（COMPLIANCE/FATCA/WORKFLOW=APPROVE）、客户经理、运营专员、系统管理员（全部 ADMIN）——6 角色。
- 用户：陈明（交易员，启用）、周丽（风控经理，**停用**）、**刘洋**（风控经理，启用，作为本步复核人）、李娜、赵敏、demo_biz（全权限）。初始密码由配置注入，种子中只存哈希。

**接口**（网关前缀 `/api/iam`）：
- `POST /auth/login` → `{accessToken, refreshToken, expiresIn}`；access token 15 分钟，refresh token 8 小时、存 Redis、可轮换。
- `POST /auth/refresh`、`POST /auth/logout`（把当前 access token 的 `jti` 写入 Redis 黑名单至其过期；删除 refresh token）。
- `GET /.well-known/jwks.json`（网关与各服务验签用）。
- `GET /me`（当前用户 + 权限矩阵）；`GET /permission-matrix`（SYSTEM≥VIEW）。

**JWT claims**：`sub`(userId)、`username`、`name`、`roles`、`perms`（如 `{"TREASURY":"OPERATE"}`）、`jti`、`iat`、`exp`、`iss=bankace-iam`。
**签名密钥**：RS256 密钥对从配置的 keystore/PEM 加载（开发环境由 infra 脚本生成并挂载，不提交仓库）；JWKS 带 `kid`，为后续轮换留口。
**控制点**：停用用户不能登录；连续 5 次密码错误锁定 15 分钟（Redis 计数）；所有登录成功/失败都写登录日志。

### 5.5 gateway（:8080）

- 路由：`/api/iam/**` → `lb://service-iam`，`/api/treasury/**` → `lb://service-treasury`（Nacos 发现，去前缀规则由计划定）。
- 鉴权：除 `/api/iam/auth/login`、`/api/iam/auth/refresh`、JWKS 外全部要求有效 JWT（Spring Security Reactive 资源服务器，JWKS 地址指向 IAM），并检查 Redis `jti` 黑名单；失败返回统一错误体 401。
- 透传：`X-Request-Id`（无则生成）、原始 `Authorization` 头（下游自行验签）。
- 限流：登录接口按 IP 用 Redis RequestRateLimiter。
- 熔断：每条路由挂 Resilience4j CircuitBreaker + 超时，降级返回统一错误体 503。
- CORS：放行配置项中的前端来源（本步无前端，预留配置）。

### 5.6 service-treasury（:8082，库 `treasury_db`）

内部按包分模块（后续若需外抽可沿包边界拆）：`trading`（定价/报价/成交/复核）、`limits`、`accounting`、`clearing`（Nostro + MT 报文）、`refdata`（本服务自持的参考数据，未来迁往 reference/marketdata 服务）、`contracts`（购汇用途与合同）。各模块只通过本模块公开的 Service 接口互调。

#### 5.6.1 参考数据（种子，Flyway）
- 币种：USD、EUR、GBP、CNY、KZT；`usdPer`（币种→USD 近似，EUR=1.085）。
- 币种对：EUR/USD（mid 1.0850，pip 0.0001，单边 2 pip）、GBP/USD、USD/KZT、USD/CNY（mid/pip/单边点差取合理值）。中间价本步为种子静态值，**marketdata 服务接入后改为从行情取**。
- 交易日历：《详解》8.3 节假日（元旦/Nauryz/劳动节/美国独立日/圣诞），按币种/市场适用；周末非营业日。
- 交易对手：Citi FX（BIC `CITIUS33`）、JP Morgan 等，带「居民/非居民」属性；对手各币种结算余额（用于余额检查）。
- 我方：BankAce BIC（`:82A:` 用，取值由计划定一个占位 BIC）；Nostro 账户：各币种代理行账户及初始余额。
- 会计科目：头寸-{CCY}、客户结算-{CCY}、点差收入-FX，带科目号与借贷方向，与《详解》8.3 科目映射风格一致。
- 四级限额初值（《详解》2.6）：集团 全行外汇敞口 9,200,000/30,000,000；对手 Citi FX 2,400,000/8,000,000、JP Morgan 5,100,000/6,000,000；产品 Spot 3,200,000/12,000,000、Forward 4,600,000/10,000,000、Swap 2,100,000/8,000,000；期限 1Y+ 远期 1,200,000/5,000,000。
- 购汇用途合同：至少 `SVC-2026-331`（用途 120 服务贸易付汇，已核验，足额）。
- **限额期初已用额**（9.2M、2.4M 等）作为**期初余额种子**直接写入（视同系统上线前的存量敞口迁移），不伪造历史成交；本步之后的占用只由成交级联产生，并写占用流水 `limit_usage(limitId, dealNo, amount, type=CONSUME)`。本步占用只增不减；释放（`RELEASE`）由后续清算/到期步骤引入，流水表已预留类型。〔实施方决定〕

#### 5.6.1a 方向口径（用户决定）
- **`side` 一律表示对手（客户）的买卖方向**，针对币种对的基础货币。`BUY` = 对手买入基础货币、我行卖出基础货币。
- 《详解》案例 1 中定价与分录口径一致（对手买 EUR），但头寸/Nostro 写反；本系统以定价+分录为准，**修正头寸与 Nostro 的符号**：对手买 EUR/USD 100 万 → 我行 EUR 头寸 −1,000,000（空头）、Nostro EUR −1,000,000 / USD +1,085,400。
- 对手结算余额检查：检查对手**支付币种**（BUY 时为 term 币种）余额是否足够支付对价。
- MT300：`:82A:` 我方、`:87A:` 对手；`:32B:`（Party A 买入）= 我行买入的 term 币种金额（USD 1,085,400），`:33B:`（Party A 卖出）= 我行卖出的基础货币金额（EUR 1,000,000）。〔实施方按 SWIFT MT300 规范核实字段语义，以上为本系统口径〕
- `SELL` 与非 USD 币种对按同一口径镜像。

#### 5.6.1b 购汇合同检查规则（用户决定）
- 触发条件：对手标记为**居民** **且** 对手买入的基础货币**不是本位币 USD** **且** 美元等值 > 50,000。
- 合同须状态「已登记/已核验」且可用额度（美元等值）≥ 本笔美元等值；批准时按美元等值扣减额度并回填（合同—成交关联）。
- 种子：「Citi FX」为**居民**对手（Citi 哈萨克斯坦当地法人，BIC `CITIUS33`）；另设非居民对手（如 JP Morgan London）用于"不触发"用例。
- 若以后确认外汇管制以 KZT 为本币，只改触发条件这一处。

#### 5.6.2 定价与报价
- 牌价：Bid = mid − 单边点差×pip，Offer = mid + 单边点差×pip。
- 有效点差：点数法 = 点数×pip；百分比法 = 点差%×mid/100。
- 客户价：客户买入基础货币 = Offer + 有效点差；卖出 = Bid − 有效点差。
- 对价 = 名义×客户价；点差收入 = 有效点差×名义（term 币种）；偏离 = |客户价−mid|/mid；美元等值 = 名义×usdPer(基础货币)。
- 金额统一 `BigDecimal`，汇率精度与金额舍入规则（按币种小数位、HALF_UP）在 common 定义。
- `POST /quotes`：入参为交易要素 + 点差方式；返回报价 id、上述全部结果、预检查结果、`expiresAt = now+30s`。报价存 Redis（TTL 30s），绑定要素指纹；**任何要素变化须重新取价**。

#### 5.6.3 成交前检查（取价时预检、提交时复检）
- **硬拦截**：名义 ≤ 0；起息日为非营业日；对手该币种余额不足；任一层限额 (已用+本笔)/限额 ≥ 100%；居民对手美元等值 > 50,000 且未引用已登记/已核验合同（或合同余额不足）；偏离 > 5%；报价过期或要素/价格与报价不一致。
- **软提醒**（需提交时显式确认）：偏离 > 0.5% 须填「偏离授权」理由；引用合同将回填台账；任一层占用 ≥ 80%。
- 检查结果以结构化列表返回 `{code, level: BLOCK|WARN, message, details}`。

#### 5.6.4 成交与复核（经办-复核分离）
- 状态机（本步子集）：`PENDING_REVIEW → ACTIVE | REJECTED`（`SETTLED` 等后续状态由清算下游步骤引入）。
- `POST /deals`（TREASURY≥OPERATE）：引用有效报价提交，生成 dealNo（`FX-{yyyy}-{序号}`，年份取业务日，序号来自数据库序列保证唯一；验收只断言格式与贯穿一致性，不强求 1248〔实施方决定〕），记审计轨迹，写 `DealSubmitted` Outbox。
- `POST /deals/{dealNo}/approve` 与 `/reject`（TREASURY≥APPROVE，**复核人 ≠ 经办人**，意见必填于驳回）：
  - 批准时在**一个 `@Transactional`** 内：重跑硬检查（**不含**报价时效——报价只约束提交时刻；限额以行级悲观锁读取，防并发超占）→ 四级限额占用（集团/对手/产品，期限层仅远期>1Y 时占用，即期不占）→ 生成复式分录（每币种借贷平衡；买入 EUR/USD 100 万 @1.0854 时为 5 行：头寸-EUR 借 1,000,000 / 客户结算-EUR 贷 1,000,000 / 客户结算-USD 借 1,085,400 / 头寸-USD 贷 1,085,200 / 点差收入-FX 贷 200，摘要含 dealNo+合同号）→ 头寸变动（EUR −1,000,000）→ 对手结算余额变动 → Nostro 变动（EUR −1,000,000、USD +1,085,400，见 §5.6.1a）→ 生成 MT300 全文（`:20:` `:32B:` `:33B:` `:36:` `:82A:` `:87A:` 等，状态 `PENDING_SEND`，参考号 `MT300-{dealNo}`）→ 合同回填 → 成交状态 ACTIVE + 审计轨迹 → Outbox 写 `DealBooked`。
  - 卖出方向、及非 USD 计价币种对按同一规则镜像生成，单测覆盖。
- 审计轨迹：每笔成交 `deal_audit(时间, 用户, 角色, 动作, 意见)`。

#### 5.6.5 查询接口（可下钻，均以 dealNo 贯穿；TREASURY≥VIEW）
- `GET /deals`、`GET /deals/{dealNo}`（含复核视图所需全部字段：点差收入、偏离、合同、筛查结论、审计轨迹）
- `GET /journal-entries?dealNo=&account=`、`GET /ledger/accounts`（科目+币种聚合借/贷/净额，可下钻到来源成交）
- `GET /positions`、`GET /limits`（四层占用与占用率）、`GET /nostro`、`GET /mt-messages?dealNo=`
- `GET /contracts`

### 5.7 错误处理
- 业务规则违反返回 422 + 检查列表；权限不足 403；未认证 401；并发冲突（如同一成交被重复批准）409；下游不可用 503。
- 批准接口幂等：已 ACTIVE 的成交重复批准返回 409，不重复级联。

## 6. 测试与验收

- 单元测试：定价公式、点差两种算法、偏离、限额占用率、分录生成（买/卖、含/不含 USD）、营业日判断、权限级别比较、事件信封序列化。
- 集成测试（Testcontainers：Postgres、Kafka、Redis）：
  - IAM：登录成功/失败/停用/锁定、JWKS 验签、登出后令牌失效。
  - Treasury：批准事务中任一步失败整体回滚（无半套分录、无 Outbox 行）；并发批准同一笔只成功一次；限额 100% 拦截；复核人=经办人被拒；Outbox 行被 Relay 投递到 Kafka、重复投递消费端去重。
- **端到端验收（经网关）**：陈明登录 → 取价 EUR/USD 买入 1,000,000、点数法 2 点、对手 Citi FX、引用 SVC-2026-331 → 断言 客户价 1.0854、对价 1,085,400、点差收入 200、美元等值 1,085,000 → 提交 → 刘洋登录批准 → 断言 5 行分录借贷平衡且金额如 §5.6.4、EUR 头寸 −1,000,000、限额 集团 10,285,000(34%)/对手 Citi 3,485,000(44%)/产品 Spot 4,285,000(36%)、Nostro EUR −1,000,000 / USD +1,085,400、合同 SVC-2026-331 额度扣减 1,085,000 并关联该成交、MT300 `:32B:USD1085400,` `:33B:EUR1000000,` `:36:1,0854` `:87A:CITIUS33`、Kafka 收到 `DealBooked`（key=dealNo）。以可重复执行的测试（或脚本）固化。
- `README` 补充：起 infra、导入 Nacos 配置、构建、启动三服务、跑验收的步骤。

## 7. 交给实施者决定的事项

- Spring Boot / Spring Cloud / Spring Cloud Alibaba 的具体兼容版本（须实际核实兼容矩阵）。
- 包名（建议 `com.bankace.*`）、模块内分层风格、DTO 映射方式。
- Outbox Relay 的批量大小、轮询间隔、退避参数；Kafka topic 分区数（单节点开发可 3 分区）。
- MT300 字段的完整集合与格式细节（以 SWIFT MT300 规范为准，至少覆盖 §5.6.4 所列字段）。
- 其余币种对的中间价/点差取值、我方占位 BIC、Nostro 初始余额、对手结算初始余额（须保证验收场景余额充足）。
- 网关去前缀规则、Nacos dataId 命名。

已由设计方先行决定（可推翻）：
- 下游服务的吊销检查：common 资源服务器配置直连 Redis 查 `jti` 黑名单（与网关同一 key 约定）。
- 初始密码：Flyway 种子只存 BCrypt 哈希，明文仅出现在开发环境说明中。
- 复核人选用「刘洋（风控经理）」——《详解》8.6 中他有一次越权修改限额失败的日志，与「有审批权、无限额管理权」不冲突。

## 8. 后续步骤（不在本步，供参照顺序）

按 `docs/架构设计.md §八` 抽服务顺序推进：integration（MT300 发送/来报匹配/付款报文）→ marketdata（替换静态中间价）→ compliance（订阅 `DealBooked` 做监控，首个事件消费者）→ reporting → wealth / fatca / workflow。每加一个服务前单独走一轮设计。
