# AIFC 平台 Demo · RFP 逐条对照表（合规追溯矩阵）

> 按 RFP 原文（第 13 财资、14 私行/财富、15 合规、16 FATCA/CRS、17 工作流、18 报表/MIS）**逐条款**对照 Demo 功能，并给出**证据页面**与**满足度**。本表用于投标/对客时逐条回应 RFP。

**满足度图例**：
- **🔵 引擎**：联动引擎做透，浏览器内有真实状态、可操作、可对账下钻。
- **🟩 演示**：定制业务数据 + 可操作交互（录入/复核/改状态/留痕），数据在前端演示库。
- **◑ 蓝图**：菜单/页面已呈现，功能点为示意（通用模板或轻交互），后续可深化。

> 证据页面以前台路由给出（如 `/platform/fx/spot`）；登录 demo_biz 后可直达。

---

## 第 13 章 · 财资 Treasury Functions

### 13 总则

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 13.1 满足前台/中台/后台三线需求 | 前台交易录入+定价、中台头寸/四级限额/风险、后台清算/会计/对账 | `/platform/fx/*`、`/platform/pos/*`、`/platform/fx/gl*` | 🔵 |
| 13.2 与核心银行集成、多法人 | 成交联动引擎接会计/清算；演示公司「AIFC Demo」多公司隔离（账户内嵌公司号）| 集成管理 `/platform/system/int-core` | 🟩 / ◑ |
| 13.3 行情接入 Bloomberg/Reuters，可参数化实时/多次取数 | 市场数据源（Bloomberg/Refinitiv/央行/ICE）+ 取数频率配置（实时 tick/每日/EOD）| `/platform/system/data-sources`、`/platform/system/fetch-freq` | 🟩 |
| 13.4–5 接入 Reuter/Bloomberg Dealing 及托管行 | 交易平台接入（FXall/Bloomberg TOMS/交易所网关 FIX）+ 托管行接口 | `/platform/system/trading-platforms`、`/platform/system/custodian` | ◑ |

### 13(a) 外汇 Foreign Exchange

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| Spot/Forward/Swap/Option/NDF 全品种 | 五类外汇产品页，共用点差定价+成交前检查+联动引擎 | `/platform/fx/spot` `forward` `swap` `options` `ndf` | 🔵 |
| 多对手掉期、不等额掉期 | 掉期产品页（成交框架一致）| `/platform/fx/swap` | ◑ |
| 特殊交易：手工输入专门汇率，佣金直入收入账，佣金合并/不合并显示 | 点差收入单独入"点差收入-FX"科目；成交票据可见佣金与对价合并/分列 | `/platform/fx/gl`（点差收入科目）| 🔵 |
| 正常成交金额进持仓 GL 并可平盘，合并持仓 GL | 成交生成"头寸-币种"分录、实时头寸；平盘生成反向分录 | `/platform/fx/gl`、`/platform/pos/realtime` | 🔵 |

### 13(b)–(d) 货币市场 / 权益基金 / 固收

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 13(b) 短长期存贷、call/notice、结构化、摊销计划、浮动利率、自动付息 | 货币市场存款/贷款（Term/Notice/Structured/Call）、计息、摊销计划 | `/platform/mm/deposits` `loans` `interest` `amortization` | 🟩 |
| 13(c) 权益/基金/指数/权证/优先股 + 公司行动（分红/拆股/合并） | 股票/基金交易、公司行动（现金/股票分红、拆股 NVDA 10:1、合并、配股）| `/platform/eq/stocks` `funds` `corporate-actions` | 🟩 |
| 13(d) 计息与贴现证券 | 债券交易（Govt/Corp/Supra）+ 估值 | `/platform/fi/bonds` `valuation` | 🟩 |

### 13(e)–(f) 交易 / 风险管理

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 13(e) 订单捕获、定价、多情景、**成交前客户余额与限额检查**、实时头寸 | 点差定价票据 + **成交前检查**（余额/四级限额硬拦截）+ 实时头寸 | `/platform/fx/spot`（新建）、`/platform/pos/realtime` | 🔵 |
| 13(f) 限额预警、异常管理、损益监控、信用与市场风险、缺口与流动性分析 | 四级限额（80%预警/100%拦截）、情景损益、VaR、期限缺口、异常处理 | `/platform/fx/limits` `scenario` `var-risk` `gap`、`/platform/workflow/exception` | 🔵 |

### 13(g) 运营 Operations

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 交易/证实/自动结算 | 成交审批即过账；轧差净额结算 | `/platform/fx/gl`、`/platform/fx/netting` | 🔵 |
| 失败结算处理流程 | 交易异常处理（重试→已结算 / 冲正→Rejected）| `/platform/workflow/exception` | 🟩 |
| 报文流 / 邮件通知 | MT 报文链；交易通知（邮件/App）| `/platform/fx/mt300` `pay`、`/platform/wm/notifications` | 🔵 / 🟩 |
| 抵押品管理 Collateral | （保证金账户示意，抵押品管理未展开）| `/platform/client/accounts`（保证金账户）| ◑ |
| Nostro 对账 | Nostro 变动 + 公司行动 Nostro 匹配 + 对账例外 | `/platform/fx/pay`、`/platform/wm/nostro-match` `recon` | 🔵 / 🟩 |
| 公司行动 | 权益公司行动 + 财富组合公司行动 | `/platform/eq/corporate-actions`、`/platform/wm/ca-process` | 🟩 |
| 自动收发 SWIFT 报文 | MT300 生成/发送、来报匹配 | `/platform/fx/mt300` `match` | 🔵 |
| AML 集成、每笔留痕 | 名单筛查可嵌任意节点；每条记录带审计轨迹 | `/platform/compliance/screening`、各页操作轨迹 | 🔵 |

### 13(h) 会计 Accounting

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| GL 映射、交易与报表可下钻 | 会计科目映射 + 成交复式分录 + 科目下钻 | `/platform/system/accounts`、`/platform/fx/gl` `gl-drill` | 🔵 |
| 驾驶舱/告警/报表/成交流/自动报文/控制框架 | 高管驾驶舱 + 控制点（成交前检查/四级限额/经办-复核）| `/platform/reports/exec-dashboard` | 🔵 / 🟩 |
| IFRS 9：债务工具分类计量、减值/ECL | 分录按 IFRS 口径入账；**ECL 减值模型未实现** | — | ◑ |
| 有效利率法、费用/佣金摊销 | 货币市场摊销计划（示意）；**有效利率法未展开** | `/platform/mm/amortization` | ◑ |

### 13(i) 报表 Reporting + 16 项基础能力

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 实时成交与头寸、P&L、按资产类别流动性、VaR 驾驶舱 | 资金业务标准报表 + 头寸 + VaR + 流动性缺口 | `/platform/reports/std-treasury`、`/platform/fx/var-risk` `gap` | 🟩 |
| i.1 客户结算指令 / i.2 经纪商 | 经纪商管理（关联 Nostro）| `/platform/cp/brokers` | ◑ |
| i.3–4 全币种客户账户 / 维护所有币种 | 多币种钱包 + 币种配置 | `/platform/client/wallet`、`/platform/system/currencies` | 🟩 |
| i.5–6 币种对汇率 / 远期与贴现率 | 汇率管理（含手工录入）| `/platform/fx/rates` | 🟩 |
| i.7 币种与日历假日 | 交易日历（法定假日/市场休市）| `/platform/system/holidays` | 🟩 |
| i.8 产品组 | 产品配置（R1–R5）| `/platform/system/products` | 🟩 |
| i.9 科目表（含 Position 与 Position Equivalent）| 会计科目表（头寸/本位币等值分录）| `/platform/system/accounts`、`/platform/fx/gl` | 🔵 |
| i.10 币种头寸报表 | 货币头寸/头寸报表 | `/platform/pos/currency` `reports` | 🟩 |
| i.11 按规则计费 / i.12 按方案计税 | 费率税费配置（管理费/申赎费/预提税/印花税）| `/platform/system/fees` | 🟩 |
| i.13 MIS | 高管驾驶舱 + RM 看板 | `/platform/reports/exec-dashboard` `rm-dashboard` | 🟩 |
| i.14 SWIFT MT3xx 系列 | MT300 外汇证实（逐字段）| `/platform/fx/mt300` | 🔵 |
| i.15 买卖价差（利润边际）| 点差定价推导 Bid/Offer + 点差收入 | `/platform/fx/spot`（点差定价）| 🔵 |
| i.16 特殊交易在同一交易内录买卖价、实际价差入账 | 点差定价票据算出点差收入并入"点差收入-FX" | `/platform/fx/spot`、`/platform/fx/gl` | 🔵 |

### 13 · 点差与成交规则（RFP 明确算法/事件）

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 点差两种约定：点数法=点数×乘数；百分比=点差×中间价/100 | **点差算法 点数法/百分比法**（完全按此公式）| `/platform/fx/spot`（点差定价）| 🔵 |
| 四类外汇：cash/tom/spot/forward；Spot/Forward/Swap/交叉币/分段日 | Spot/Forward/Swap/NDF 产品；交叉币对（EUR/KZT 等）| `/platform/fx/*` | 🔵 / ◑ |
| MT100/MT202 付款、MT210 收款通知、MT300 证实（自动生成）| MT300 证实 + 付款收款（pacs.008/009、camt.057 ↔ MT103/202/210）| `/platform/fx/mt300` `pay` | 🔵 |
| **来报自动匹配**：MT300 与原成交核对、标记已证实 | 来报匹配逐字段核对，不一致进队列 | `/platform/fx/match` | 🔵 |
| 同日同对手轧差（按币种对或币种）| 轧差结算（按币种净额分录）| `/platform/fx/netting` | 🔵 |
| 远期期权日、到期日展期、FX rollover | 远期产品（展期示意）| `/platform/fx/forward` | ◑ |
| **派生汇率与用户输入汇率的偏离范围，参数化（Normal 0.5% / Max 5%）** | **成交前检查：偏离 >0.5% 需授权理由、>5% 硬拦截**（与 RFP 数值一致）| `/platform/fx/spot`（成交前检查）| 🔵 |
| 对手限额跟踪 | 四级限额"对手层" | `/platform/fx/limits` | 🔵 |
| 分段起息日（两腿不同）| 远期/掉期起息（示意）| `/platform/fx/swap` | ◑ |
| 偏离超阈值提示 override | 偏离授权（填理由）软提醒 | `/platform/fx/spot` | 🔵 |
| FX 成交事件：Booking/Revaluation/Rollover/Amendment/Liquidation/Settlement/Swift | Booking（联动入账）/ Settlement / Swift（MT300）已有；Revaluation/Rollover/Amendment 示意 | `/platform/fx/spot`、`/platform/fx/mt300` | 🔵 / ◑ |
| 会计分录遵循国际准则、最大自动化 | 成交即自动复式分录（IFRS 口径）| `/platform/fx/gl` | 🔵 |

---

## 第 14 章 · 私行/财富 Private Banking / Wealth

### 14 通用能力 Common

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 14.1 多角色 Ops Maker/Checker/RM/Compliance/Admin | 权限矩阵（6 角色 × 7 模块）+ 经办/复核/合规角色标注 | `/platform/system/permissions` | 🟩 |
| 14.2 各角色待办队列 | 工作台待办 + 各模块复核队列 | 各模块"复核审批"页 | 🟩 |
| 14.3 工作流 + 严格职责分离（maker-checker）| 下单/KYC/开户/交易全走经办-复核 | `/platform/wm/orders`、`/platform/workflow/*` | 🟩 |
| 14.4 交易级附件 | （附件上传示意于服务中心/文档）| `/platform/client/svc-kyc-upload` | ◑ |
| 14.5 工具：权益/债券/基金/期权/期货/商品/结构化 | 权益/固收/基金/结构化（期货/商品为蓝图）| `/platform/eq/*` `/platform/fi/*`、持仓五类 | 🟩 / ◑ |
| 14.6 保证金及保证金交易 | 保证金账户（MG-00817）示意 | `/platform/client/accounts` | ◑ |
| 14.7 与核心银行集成 | 账户/账务联动 | — | ◑ |

### 14(a)–(b) 设置 / 工具主数据

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 14(a).1 费用类型（月/年/交易额/客户分层/阶梯/组合，可按客户）| 费用类型（管理/托管/佣金/绩效/投顾/账户服务）+ 客户分层费率 | `/platform/wm/fee-types` `fee-rates` | 🟩 |
| 14(a).2 经纪商挂 Nostro | 经纪商管理（关联 Nostro）| `/platform/cp/brokers` | ◑ |
| 14(a).3 自动取 FX 汇率（Oanda/XE/Reuters/Bloomberg）+ 加点 | 汇率管理 + 市场数据源 | `/platform/fx/rates`、`/platform/system/data-sources` | 🟩 |
| 14(a).4 风险画像 | 风险问卷 + 画像报告 | `/platform/client/risk-questionnaire` `risk-report` | 🟩 |
| 14(a).5 按画像生成模型组合 | 模型组合（C2–C5 配置+预期收益）| `/platform/client/model-recommended` | 🟩 |
| 14(a).6 财务规划模块 | 理财目标 + 规划报告 | `/platform/client/goal-setting` `planning-report` | 🟩 |
| 14(b) 工具主数据 + LIVE/定时价格同步 | 价格同步（外汇/债券/股票/基金净值）| `/platform/system/price-sync` | 🟩 |

### 14(c) 交易管理 Transaction Management

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| c.1 订单捕获(买卖)/修改/审批/申购/赎回/转入出/冲正 | 订单录入（买卖/申赎）+ 经办-复核 | `/platform/wm/orders` | 🟩 |
| c.2 通知经纪商/交易员 | 交易通知 | `/platform/wm/notifications` | 🟩 |
| c.3 自动更新客户组合 | 成交即入组合持仓/估值 | `/platform/wm/valuation` | 🟩 |
| c.4 每笔自动邮件/SMS（可定制文案）| 交易通知（成交确认/交割提醒，邮件/App）| `/platform/wm/notifications` | 🟩 |
| c.5 起息日分录、未来组合更新 | （结算管理/未来起息示意）| `/platform/wm/settlement` | ◑ |
| c.6 现金账户冻结/留置 | （保证金/冻结示意）| `/platform/client/wallet` | ◑ |
| c.7 交叉币交易 | 客户端外汇下单（EUR/USD）| `/platform/client/trade-fx` | 🟩 |
| c.8 自动跟踪过账结算 | 结算管理 + 交割记录 | `/platform/wm/settlement`、`/platform/client/settlement` | 🟩 |
| c.9 更新托管并生成组合对账单 | 托管同步 + 组合对账单 | `/platform/wm/holdings-sync`、`/platform/client/stmt-monthly` | 🟩 |

### 14(d)–(g) 公司行动 / 组合 / 托管 / 对账

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 14(d) 公司行动全证券、Nostro 跟踪、Bloomberg/Reuters 推送 Inbox、高效处理调整证券/现金 | 公司行动（分红/拆股/合并/配股）+ Nostro 匹配 + 来源 Bloomberg/Reuters | `/platform/wm/ca-notify` `ca-process` `nostro-match` | 🟩 |
| 14(e).1 组合创建/维护/估值/分析/业绩/会计/预警 | 组合创建/估值/分析/预警/再平衡 | `/platform/wm/portfolios` `valuation` `analysis` `alerts` `rebalance` | 🟩 |
| 14(e).2 按频率生成对账单 + 邮件 + 临时 | 组合对账单（月/季/年/临时）| `/platform/client/stmt-monthly` … `stmt-adhoc` | 🟩 |
| 14(e).3 按资产类别/风险/币种/行业/地区分析 | 组合分析多维 | `/platform/wm/analysis`、`/platform/client/portfolio-analysis` | 🟩 |
| 14(e).4 持仓转入出不影响现金 | 免费交割 FOP | `/platform/wm/fop` | 🟩 |
| 14(e).5 组合预警 | 五类预警（偏离/集中度/适当性/现金/业绩）| `/platform/wm/alerts` | 🟩 |
| 14(e).6 再平衡 | 组合再平衡 | `/platform/wm/rebalance` | 🟩 |
| 14(e).7 多辖区所得税 | 税务报表（预提税/多辖区）| `/platform/client/tax-income` | ◑ |
| 14(f) 托管：从成交与 FOP 自动捕获证券（上市/非上市）| 证券托管 + FOP | `/platform/wm/custody` `fop` | 🟩 |
| 14(g) 对账：上传经纪商持仓多格式、EOD 自动对账、例外报表邮件+系统 | 日终对账（托管 vs 内部）+ 例外处理 | `/platform/wm/recon` `exceptions` | 🟩 |

### 14(h)–(i) 网银集成 / 报表看板

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 14(h).1 集成网银门户+App+核心银行 | 客户端投资者门户（8 模块）| `/platform/client/*` | 🟩 |
| 14(h).2 客户提交投资请求 | 客户端下单 + 服务请求 | `/platform/client/trade-stock`、`/platform/client/rm-service-request` | 🟩 |
| 14(h).3 查看持仓/损益/对账单、多维分析 | 我的投资 + 持仓/收益/分析 | `/platform/client/portfolio` `holdings-stock` `pnl-realized` | 🟩 |
| 14(h).4 **360 客户仪表盘** | 投资全景（客户 360）| `/platform/client/home` | 🟩 |
| 14(h).5 财务规划 | 财务规划模块 | `/platform/client/goal-setting` | 🟩 |
| 14(h).6 查询/投诉 | 查询与投诉 | `/platform/client/svc-inquiry` `svc-complaint` | 🟩 |
| 14(i).1 RM 看板 | RM 业绩看板 | `/platform/reports/rm-dashboard` | 🟩 |
| 14(i).2 机构看板（敞口 币种/行业/资产类别/地区/证券）| 高管驾驶舱（业务线构成/AUM）| `/platform/reports/exec-dashboard` | 🟩 |
| 14(i).3 客户/RM/偏离/例外报表（控制点）| 标准报表（财富/合规）+ 对账例外 | `/platform/reports/std-wealth` `std-compliance` | 🟩 |
| 14(i).4–8 组合/资产/标的业绩、AUM 与业务量、营收(RM/地区)、客户/AUM 报表 | 驾驶舱 KPI + 业务量分析 + RM 排名 | `/platform/reports/exec-dashboard` `volume` `rm-dashboard` | 🟩 |

---

## 第 15 章 · 合规 / 金融犯罪防范

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 总则：筛查与检查嵌入各流程、过程防错、实时+事后监控、画像+情景比对、告警、持续+监管报送、MiFID II | 名单筛查可嵌任意节点、交易监控（实时+事后）、画像比对、预警队列、监管报送、MiFID II | `/platform/compliance/*` | 🟩 |
| 15.1 开户内置名单筛查，结果留存 | 开户流程合规前置检查 + 实时筛查留痕 | `/platform/workflow/onboard`、`/platform/compliance/screening` | 🟩 |
| 15.2 全利益相关方 KYC（个人/股东/董事/授权人）| KYC + 关联方穿透（UBO/董事/配偶）| `/platform/compliance/kyc` `related-parties` | 🟩 |
| 15.3 客户画像 + 交易画像 | 画像比对（申报 vs 实际）| `/platform/compliance/profile-compare` | 🟩 |
| 15.4 来账筛查汇款人/机构/国家，命中进合规拒绝队列，其余放行 | 实时筛查命中 → 命中处置队列 | `/platform/compliance/screening` `screen-hits` | 🟩 |
| 15.5 去账筛查汇款人/收款人/机构/国家 | 同上（可嵌成交/付款节点）| `/platform/compliance/screening` | 🟩 |
| 15.6 实时告警：交易不符申报画像 → 合规 override | 画像比对偏离 → 告警（可覆盖处理）| `/platform/compliance/profile-compare` `alerts` | 🟩 |
| 15.7 模式类告警 | 监控规则（结构化/高频/整数金额等）| `/platform/compliance/monitor-rules` `monitor-rt` | 🟩 |
| 15.8 命中实时告警进拒绝队列 | 预警队列（名单来源）| `/platform/compliance/alerts` | 🟩 |
| 15.9 周期批量筛查全账户与关联方 | 批量筛查（全量客户）| `/platform/compliance/batch-screening` | 🟩 |
| 15.10 覆盖其他模块所有合规点 | 购汇用途核验 + 交易监控跨模块吃流水 | `/platform/compliance/purpose-monitor` `monitor-rt` | 🟩 |
| MiFID II | 适当性 + 披露 + 合规审计 | `/platform/compliance/suitability` `disclosure` `audit` | 🟩 |

---

## 第 16 章 · FATCA / CRS

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 采集 Indicia（部分字段可设必填）| Indicia 采集 + 必填字段配置 | `/platform/fatca/indicia`、`/platform/fatca/required-fields` | 🟩 |
| 按 FATCA/CRS 框架分类账户 | 账户自动分类（规则引擎）| `/platform/fatca/auto-classify` | 🟩 |
| 一键生成所需报表 | FATCA/CRS 报表 | `/platform/fatca/fatca-report` `crs-report` | 🟩 |
| 金额拆分 + 控制人 | 金额拆分 + 控制人报表（穿透）| `/platform/fatca/amount-split` `controlling-person` | 🟩 |
| 按客户提交信息校验分类 | Indicia 校验 + 分类交叉校验 | `/platform/fatca/indicia-validation` `class-validation` | 🟩 |
| 与核心银行集成、可升级/未来就绪 | 分类规则可配置（改规则不改代码）| `/platform/fatca/class-rules` | 🟩 / ◑ |

---

## 第 17 章 · 工作流 Workflow

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 手工提交的开户 + 交易处理提供工作流 | 开户工作流（多阶段+合规内嵌）+ 手工交易工作流（录入-审批-结算-异常）+ 流程模板/审批规则/通知配置 | `/platform/workflow/onboard` `approval` `compliance-review` `manual-trade` `trade-approval` `exception` `templates` `approval-rules` | 🟩 |

---

## 第 18 章 · 报表 / MIS

| RFP 要求 | Demo 对应 | 证据页面 | 满足度 |
|---|---|---|---|
| 覆盖所有模块的详细报表，周期/临时 + 过滤 | 标准报表（5 条线）+ 自助报表生成器（数据集/字段/过滤）+ 定时报表 | `/platform/reports/std-*` `builder` `scheduled` | 🟩 |
| 导出 Excel/CSV/PDF/Word/Text 等 | 导出与分发（Excel/CSV/PDF/Word）+ 订阅 | `/platform/reports/export` `subscriptions` | 🟩 |

---

## 满足度总览

| 章节 | 🔵 引擎（做透）| 🟩 演示（可操作）| ◑ 蓝图/部分 |
|---|---|---|---|
| 13 财资 | 外汇点差定价+成交前检查（含 0.5%/5% 偏离、余额/四级限额）、成交联动引擎（分录/头寸/限额/Nostro/MT300）、来报匹配、轧差、科目下钻、风险三件套 | 货币市场/权益/固收、汇率/日历/科目/费税配置、头寸报表、驾驶舱 | 抵押品管理、IFRS 9 ECL 减值、有效利率摊销、远期期权日/展期细节 |
| 14 财富 | —（经办-复核与组合联动，归于演示）| 客户管理/下单/组合估值/托管/公司行动/对账/费用、客户端 8 模块、RM 与机构看板 | 保证金交易、起息日冻结/留置、多辖区税、附件 |
| 15 合规 | — | KYC+关联方、名单筛查（实时/批量/命中处置）、交易监控（规则/实时/事后/画像）、预警队列、SAR/STR、监管报表、MiFID II、购汇用途核验 | — |
| 16 FATCA/CRS | — | Indicia 采集/校验、自动分类、报表、金额拆分、控制人、规则/必填配置 | 核心银行深度集成 |
| 17 工作流 | — | 开户/交易工作流、异常处理、模板/规则/通知配置 | — |
| 18 报表/MIS | — | 标准报表、自助生成器、驾驶舱、导出订阅 | — |

**结论**：RFP 第 13（财资）的核心——**点差定价（点数法/百分比，偏离 0.5%/5%）、成交前余额与限额检查、成交联动入账、SWIFT MT300 与来报匹配、轧差**——均做到**🔵 引擎级**，与 RFP 原文逐条对应；第 14–18 章以**🟩 可操作演示**覆盖完整菜单与业务逻辑；少数深度能力（抵押品、IFRS 9 ECL、保证金交易）标为**◑ 蓝图**，为后续实现预留。

> 配套：《业务场景演示文档》（场景走查）·《功能说明文档》（功能点清单）·《功能与业务逻辑详解》（逻辑+端到端+附录）·《演示手册/EN Walkthrough》（逐屏脚本）。本表为 RFP 逐条回应。
