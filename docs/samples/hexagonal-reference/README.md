# 六边形分层 · 单体↔微服务可切换 参考样板

> **这是隔离的「模式参考」，不是本项目的真实构建模块。**
> 它独立成一个 Maven 工程（自带根 `pom.xml`），**不被仓库根 pom 聚合**，刻意用 `com.bankace.core.*` / `com.bankace.treasury.*` 包名，以免与正式实现（`com.bankace.common.*`、minimal-loop）混淆或撞车。
> 配套规范见 `../../业务代码分层与可演进规范.md`。

## 它演示什么
一个 `treasury` 服务的四层结构（domain / application / infra / bootstrap），重点是**同一份业务代码**（`ConfirmDealUseCase`）通过**端口 + 条件装配适配器**，在两种部署形态下复用：

- `app.topology=monolith`（默认）→ 本地适配器（进程内调用 + `ApplicationEventPublisher`）
- `app.topology=distributed` → 分布式适配器（Feign + Kafka）

并用 `LayeredArchitectureTest`（ArchUnit）守住"业务层不依赖分布式技术"的边界。

## 构建 / 运行（需 JDK 21 + 联网拉依赖）
```bash
cd docs/samples/hexagonal-reference
mvn -q -DskipTests package                                   # 或用你项目的 ./mvnw

# 单体形态运行
java -jar service-treasury/treasury-bootstrap/target/treasury-bootstrap-*.jar
curl -X POST http://localhost:8081/api/deals/FX-2026-1248/confirm    # 内置种子成交

# 架构守护测试
mvn -q -pl service-treasury/treasury-bootstrap test
```
切微服务形态：加 `--app.topology=distributed`（需另起 limit-service 与 Kafka），业务代码不变。

## 如何用到正式工程
把这里的**分层约定、端口-适配器写法、ArchUnit 规则**搬到正式模块即可，但正式工程请用自己的
`com.bankace.common.*` 约定与真实技术栈（JPA 适配器、Outbox 中继、Nacos 等），不要直接引用本样板的内存实现与示例包名。
