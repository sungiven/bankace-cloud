# BankAce Cloud 第一步最小闭环 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 跑通「登录 → 网关 → FX 即期取价/提交/复核批准 → 同事务级联（限额/分录/头寸/Nostro/MT300/合同）→ Outbox → Kafka `DealBooked`」。

**Architecture:** Maven 多模块：`common-core`（库：错误码、鉴权上下文、事件信封、Outbox、幂等）+ `gateway`（Spring Cloud Gateway WebFlux）+ `service-iam`（RS256 JWT + JWKS）+ `service-treasury`（内部按包分模块，批准在一个本地事务内级联）。服务注册/配置走 Nacos，DB-per-service（同一 PG 实例不同库），事件经自建 Outbox 表 + 轮询 Relay 投递 Kafka。

**Tech Stack:** Java 21 · Spring Boot 3.5.16 · Spring Cloud 2025.0.3 · Spring Cloud Alibaba 2025.0.0.0（Nacos client 3.0.3）· Spring Security OAuth2 Resource Server / JOSE (Nimbus) · Spring Data JPA + Flyway · PostgreSQL 16 · Redis 7 · Kafka 4.x (KRaft) · Resilience4j · JUnit 5 + Testcontainers（Boot 管理版本）· Docker Compose

**Spec:** `docs/superpowers/specs/2026-12-04-minimal-loop-design.md`（执行者须同时阅读）

## Global Constraints

- 构建一律 `./mvnw`；Java 21（`.sdkmanrc` = `java=21.0.13.1.2-amzn`）。在 Claude Code 会话中运行时先 `source ~/.sdkman/bin/sdkman-init.sh && sdk env`。
- 当前会话 shell 不在 docker 组：所有 `docker …` 及**需要 Testcontainers 的 `./mvnw` 命令**都包一层 `sg docker -c '…'`。
- 端口：gateway 8080、service-iam 8081、service-treasury 8082；容器：PG **15432**、Redis **16379**、Nacos 8848/9848（控制台 → 宿主机 **18080**，避开网关 8080）、Kafka 9092、Kafka UI 8090。
- 基础包名 `com.bankace`；groupId `com.bankace`；版本 `0.1.0-SNAPSHOT`。
- 金额一律 `BigDecimal`；币种小数位：USD/EUR/GBP/CNY = 2，KZT = 2；汇率 scale 8 存储，舍入 `HALF_UP`。
- 业务日配置 `bankace.business-date=2026-11-11`；本位币 USD。
- 错误体统一 `{code, message, details, traceId}`；错误码前缀 `COM-`、`IAM-`、`TRE-`、`GW-`。
- Kafka topic `bankace.treasury.deal.v1`，key = dealNo，事件类型 `DealSubmitted` / `DealRejected` / `DealBooked`。
- Flyway：common 迁移放 `classpath:db/common`，版本 `V1_0_x__`；各服务迁移放 `classpath:db/migration`，版本从 `V2__` 起；种子迁移文件名以 `__seed_` 区分。
- 各服务测试不依赖 Nacos：`src/test/resources/application.yml` 关闭 `spring.cloud.nacos.discovery.enabled`、`spring.cloud.nacos.config.enabled`、`spring.cloud.nacos.config.import-check.enabled`。
- `side` 一律是**对手（客户）**对基础货币的买卖方向（spec §5.6.1a）。

## Review Focus

1. **并发批准两笔不同成交共同挤爆同一限额**：单笔各自不超、合计超 100% → 恰好一笔失败 `LIMIT_EXCEEDED`，限额 used 不超过 limit（Task 13 测试 `concurrentApprovalsCannotJointlyExceedLimit`）。
2. **Kafka 不可用时 Outbox 不丢不阻塞**：发送失败 → 行保持 `PENDING`、`attempts+1`、`next_attempt_at` 后移；Kafka 恢复后被投递（Task 5 测试 `relayKeepsRowPendingAndBacksOffWhenKafkaFails`）。
3. **同一报价被重复提交**：报价单次有效，第二次提交返回 `QUOTE_EXPIRED`，不会生成第二笔成交（Task 12 测试 `quoteIsSingleUse`）。
4. **起息日早于业务日 / 落在 term 币种假日**（如 USD 2026-12-25）→ 硬拦截（Task 11 测试 `valueDateInPastIsBlocked`、`termCurrencyHolidayIsBlocked`）。
5. **令牌直达服务（绕过网关）**：直接调用 treasury 时无令牌 401、已吊销 jti 401、IAM 签发的有效令牌通过（Task 4 测试 `resourceServerRejectsRevokedToken`）。

---

## File Structure

```
pom.xml                                   父 POM（BOM、插件、modules）
mvnw, mvnw.cmd, .mvn/wrapper/             Maven Wrapper
infra/docker-compose.yml
infra/postgres/init/01-databases.sql      iam_db/treasury_db + 账号
infra/nacos/config/*.yaml                 Nacos 配置源文件（dataId 同名）
infra/nacos/import-config.sh              创建 dev 命名空间并导入配置
infra/keys/gen-jwt-keys.sh                生成 infra/keys/dev/jwt-{private,public}.pem（gitignore）
common-core/src/main/java/com/bankace/common/
  money/Money.java                        币种小数位与舍入
  error/{ErrorCode,CommonErrorCode,BusinessException,ApiError,GlobalExceptionHandler}.java
  event/{EventEnvelope,EventJson}.java
  outbox/{OutboxPublisher,OutboxRelay,OutboxProperties,OutboxAutoConfiguration}.java
  idempotency/IdempotentHandler.java
  security/{Module,PermissionLevel,CurrentUser,CurrentUsers,RequirePermission,PermissionAspect,
            RevocationKeys,RevokedTokenChecker,RedisRevokedTokenChecker,
            BankaceSecurityProperties,ResourceServerAutoConfiguration}.java
common-core/src/main/resources/db/common/V1_0_1__outbox_event.sql, V1_0_2__processed_event.sql
common-core/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
service-iam/src/main/java/com/bankace/iam/
  IamApplication.java
  user/{UserEntity,RoleEntity,RolePermissionEntity,UserRepository,RolePermissionRepository,
        DevPasswordInitializer}.java
  auth/{AuthController,AuthService,LoginLogEntity,LoginLogRepository,LoginAttemptGuard,
        RefreshTokenStore,IamErrorCode}.java
  jwt/{JwtKeyProvider,JwtTokenService,JwksController,IamJwtProperties}.java
  me/{MeController,PermissionMatrixController}.java
service-iam/src/main/resources/db/migration/V2__iam_schema.sql, V3__seed_iam.sql
gateway/src/main/java/com/bankace/gateway/
  GatewayApplication.java
  security/{GatewaySecurityConfig,RevokedJtiWebFilter}.java
  filter/RequestIdGlobalFilter.java
  ratelimit/ClientIpKeyResolver.java
  fallback/FallbackController.java
service-treasury/src/main/java/com/bankace/treasury/
  TreasuryApplication.java, TreasuryProperties.java
  refdata/      Currency*, CurrencyPair*, Holiday*, BusinessCalendar, Counterparty*, CounterpartyBalance*,
                NostroAccount*, GlAccount*
  pricing/      Side, SpreadMethod, PricingRequest, PricingResult, PricingEngine
  trading/      QuoteRequest, QuoteResponse, Quote, QuoteStore, QuoteService, QuoteController,
                CheckCode, CheckLevel, CheckResult, PreTradeChecker,
                DealEntity, DealStatus, DealAuditEntity, DealRepository, DealAuditRepository,
                DealNumberGenerator, DealService, DealController, TreasuryErrorCode,
                event/{DealSubmitted,DealRejected,DealBooked,DealEventPublisher}
  limits/       LimitLevel, LimitLineEntity, LimitUsageEntity, LimitRepository, LimitUsageRepository, LimitService
  accounting/   JournalEntryEntity, JournalEntryRepository, AccountingService, LedgerQueryService
  clearing/     PositionEntity, PositionRepository, PositionService, NostroService,
                MtMessageEntity, MtMessageRepository, Mt300Builder, SwiftFormat
  contracts/    PurposeContractEntity, ContractDealLinkEntity, ContractRepository, ContractService
  booking/      DealBookingService, BookingResult
  query/        TreasuryQueryController
service-treasury/src/main/resources/db/migration/V2__treasury_schema.sql, V3__seed_treasury_refdata.sql
e2e-tests/                                验收（profile e2e，默认不构建）
```

---

### Task 1: Maven 多模块骨架 + Wrapper

**Files:**
- Create: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `common-core/pom.xml`, `gateway/pom.xml`, `service-iam/pom.xml`, `service-treasury/pom.xml`
- Modify: `.gitignore`（追加 `infra/keys/dev/`）

**Interfaces:**
- Produces: 父 POM 属性 `java.version=21`、`spring-cloud.version=2025.0.3`、`spring-cloud-alibaba.version=2025.0.0.0`；parent = `spring-boot-starter-parent:3.5.16`；`dependencyManagement` 导入 `spring-cloud-dependencies` 与 `spring-cloud-alibaba-dependencies` BOM，并声明 `com.bankace:common-core:${project.version}`。默认 modules：`common-core, gateway, service-iam, service-treasury`；profile `e2e` 追加 `e2e-tests`。

- [ ] **Step 1: 生成 Wrapper**

本机无 `mvn`：`source ~/.sdkman/bin/sdkman-init.sh && sdk install maven` 后在仓库根执行 `mvn -N wrapper:wrapper -Dmaven=<sdk 安装的 3.9.x 版本>`。

- [ ] **Step 2: 写父 POM 与四个子模块 POM**

`common-core` packaging jar，**不**带 spring-boot-maven-plugin；依赖均以 `<optional>true</optional>` 声明：`spring-boot-autoconfigure`、`spring-web`、`spring-webmvc`、`spring-jdbc`、`spring-kafka`、`spring-boot-starter-data-redis`、`spring-boot-starter-oauth2-resource-server`、`spring-boot-starter-aop`、`jackson-databind`、`jackson-datatype-jsr310`。三个服务带 spring-boot-maven-plugin，依赖：
- gateway：`spring-cloud-starter-gateway-server-webflux`、`spring-cloud-starter-alibaba-nacos-discovery`、`spring-cloud-starter-alibaba-nacos-config`、`spring-cloud-starter-loadbalancer`、`spring-cloud-starter-circuitbreaker-reactor-resilience4j`、`spring-boot-starter-oauth2-resource-server`、`spring-boot-starter-data-redis-reactive`、`spring-boot-starter-actuator`、common-core。
- service-iam / service-treasury：`spring-boot-starter-web`、`-data-jpa`、`-validation`、`-security`、`-oauth2-resource-server`、`-data-redis`、`-aop`、`-actuator`、`spring-kafka`、`flyway-core`、`flyway-database-postgresql`、`postgresql`、nacos discovery+config、common-core；test：`spring-boot-starter-test`、`spring-boot-testcontainers`、`testcontainers:postgresql`、`testcontainers:kafka`、`com.redis:testcontainers-redis`（或 `GenericContainer` redis:7），`spring-kafka-test`、`spring-security-test`。

- [ ] **Step 3: 验证**

Run: `./mvnw -q -DskipTests package`
Expected: BUILD SUCCESS（各模块暂无代码，服务模块放一个空 `*Application` 主类以便 repackage）。

- [ ] **Step 4: Commit**

```bash
git add pom.xml mvnw mvnw.cmd .mvn .gitignore common-core gateway service-iam service-treasury
git commit -m "build: Maven 多模块骨架与 Wrapper"
```

---

### Task 2: 基础设施 compose + Nacos 配置 + JWT 密钥脚本

**Files:**
- Create: `infra/docker-compose.yml`, `infra/postgres/init/01-databases.sql`, `infra/nacos/config/bankace-common.yaml`, `infra/nacos/config/gateway.yaml`, `infra/nacos/config/service-iam.yaml`, `infra/nacos/config/service-treasury.yaml`, `infra/nacos/import-config.sh`, `infra/keys/gen-jwt-keys.sh`, `infra/README.md`

**Interfaces:**
- Produces:
  - compose 服务名：`postgres`(postgres:16, 15432:5432)、`redis`(redis:7, 16379:6379)、`nacos`(nacos/nacos-server:v3.3.1, MODE=standalone, 8848/9848, 控制台容器 8080→宿主 18080；按 Nacos 3 要求设置 `NACOS_AUTH_TOKEN`(≥32 字节 base64)、`NACOS_AUTH_IDENTITY_KEY/VALUE`，客户端鉴权关闭)、`kafka`(apache/kafka:4.x KRaft 单节点, 9092, `KAFKA_AUTO_CREATE_TOPICS_ENABLE=false`)、`kafka-init`(一次性创建 topic `bankace.treasury.deal.v1` 3 分区)、`kafka-ui`(kafbat/kafka-ui, 8090)。全部带 healthcheck。
  - PG：库 `iam_db`(账号 `iam`/`iam`)、`treasury_db`(账号 `treasury`/`treasury`)，各账号只拥有自己的库。
  - Nacos 命名空间 `dev`，group `BANKACE`，dataId = `bankace-common.yaml`（Kafka bootstrap、Redis 16379、`bankace.security.jwk-set-uri: http://localhost:8081/.well-known/jwks.json`、`bankace.business-date`）及每服务 `{spring.application.name}.yaml`（数据源 `jdbc:postgresql://localhost:15432/<db>`、端口等）。
  - 服务端 `application.yml` 约定：`spring.config.import: optional:nacos:bankace-common.yaml?group=BANKACE, optional:nacos:${spring.application.name}.yaml?group=BANKACE`，`spring.cloud.nacos.server-addr: localhost:8848`，`namespace: dev`。
  - 密钥：`infra/keys/dev/jwt-private.pem`(PKCS#8)、`jwt-public.pem`，kid `bankace-dev-1`。

- [ ] **Step 1: 写 compose、init SQL、密钥脚本**
- [ ] **Step 2: 起基础设施并验证健康**

Run: `sg docker -c 'docker compose -f infra/docker-compose.yml up -d --wait' && sg docker -c 'docker compose -f infra/docker-compose.yml ps'`
Expected: postgres/redis/nacos/kafka/kafka-ui 均 `healthy`/`running`，kafka-init 退出码 0。

- [ ] **Step 3: 写 Nacos 配置与导入脚本（使用 Nacos 3 Admin API：先建命名空间 `dev`，再逐个发布 `infra/nacos/config/*.yaml`，type=yaml）**
- [ ] **Step 4: 验证导入与密钥**

Run: `bash infra/nacos/import-config.sh && curl -s "http://localhost:8848/nacos/v3/admin/cs/config?dataId=bankace-common.yaml&groupName=BANKACE&namespaceId=dev" | grep -q kafka && bash infra/keys/gen-jwt-keys.sh && openssl pkey -in infra/keys/dev/jwt-private.pem -noout && echo OK`
Expected: `OK`；`psql -h localhost -p 15432 -U treasury -d treasury_db -c 'select 1'`（密码 treasury）成功。

- [ ] **Step 5: Commit**（不提交 `infra/keys/dev/`）

```bash
git add infra
git commit -m "infra: docker-compose(Nacos/Kafka/Redis/PG)、Nacos 配置导入、JWT 密钥脚本"
```

---

### Task 3: common-core —— 金额、错误体、事件信封

**Files:**
- Create: `common-core/src/main/java/com/bankace/common/money/Money.java`, `error/*.java`, `event/EventEnvelope.java`, `event/EventJson.java`
- Test: `common-core/src/test/java/com/bankace/common/{money/MoneyTest,error/GlobalExceptionHandlerTest,event/EventEnvelopeTest}.java`

**Interfaces:**
- Produces:
  - `Money.decimals(String ccy) -> int`（未知币种抛 `IllegalArgumentException`）；`Money.round(BigDecimal amount, String ccy) -> BigDecimal`（HALF_UP）；`Money.RATE_SCALE = 8`。
  - `interface ErrorCode { String code(); HttpStatus status(); }`；`enum CommonErrorCode implements ErrorCode { VALIDATION("COM-4000",400), UNAUTHENTICATED("COM-4010",401), FORBIDDEN("COM-4030",403), NOT_FOUND("COM-4040",404), CONFLICT("COM-4090",409), BUSINESS_RULE("COM-4220",422), UNAVAILABLE("COM-5030",503), INTERNAL("COM-5000",500) }`。
  - `class BusinessException extends RuntimeException { BusinessException(ErrorCode code, String message); BusinessException(ErrorCode code, String message, Object details); ErrorCode getCode(); Object getDetails(); }`。
  - `record ApiError(String code, String message, Object details, String traceId)`；traceId 取 MDC `requestId`，否则请求头 `X-Request-Id`。
  - `GlobalExceptionHandler`（`@RestControllerAdvice`，仅 servlet 环境，经自动配置注册）：`BusinessException`→其 status；`MethodArgumentNotValidException`→COM-4000 并在 details 列字段错误；`AccessDeniedException`→COM-4030；其它→COM-5000（不泄露堆栈）。
  - `record EventEnvelope<T>(UUID eventId, String eventType, int eventVersion, String aggregateType, String aggregateId, Instant occurredAt, String producer, String traceId, T payload)`；`static <T> EventEnvelope<T> of(String eventType, String aggregateType, String aggregateId, String producer, T payload)`（eventId 随机，eventVersion=1，traceId 取 MDC `requestId`）。
  - `EventJson.mapper() -> ObjectMapper`（JavaTimeModule、ISO 时间、`BigDecimal` 以 plain string 输出）。

- [ ] **Step 1: 写失败测试**

```java
@Test void roundsByCurrencyDecimals() {
  assertThat(Money.round(new BigDecimal("1085400.004"), "USD")).isEqualByComparingTo("1085400.00");
  assertThat(Money.round(new BigDecimal("0.005"), "EUR")).isEqualByComparingTo("0.01");
  assertThatThrownBy(() -> Money.decimals("XXX")).isInstanceOf(IllegalArgumentException.class);
}
@Test void businessExceptionMapsToApiError() // MockMvc standalone + 抛 BusinessException(CommonErrorCode.BUSINESS_RULE,"x", List.of("d"))
  // 断言 status 422, $.code=="COM-4220", $.details[0]=="d", $.traceId == 请求头 X-Request-Id
@Test void envelopeRoundTripsJsonWithPlainBigDecimal() {
  var env = EventEnvelope.of("DealBooked","Deal","FX-2026-1","service-treasury", Map.of("amount", new BigDecimal("1E+6")));
  String json = EventJson.mapper().writeValueAsString(env);
  assertThat(json).contains("\"amount\":1000000").contains("\"eventVersion\":1");
  assertThat(EventJson.mapper().readValue(json, EventEnvelope.class).eventId()).isEqualTo(env.eventId());
}
```

- [ ] **Step 2: 运行确认失败**：`./mvnw -q -pl common-core test` → 编译失败/FAIL
- [ ] **Step 3: 实现上述类型**
- [ ] **Step 4: 运行通过**：`./mvnw -q -pl common-core test` → PASS
- [ ] **Step 5: Commit** `feat(common): 金额舍入、统一错误体、事件信封`

---

### Task 4: common-core —— 鉴权上下文与资源服务器自动配置

**Files:**
- Create: `common-core/src/main/java/com/bankace/common/security/*.java`、`META-INF/spring/...AutoConfiguration.imports`
- Test: `common-core/src/test/java/com/bankace/common/security/{PermissionLevelTest,CurrentUserTest,ResourceServerAutoConfigurationTest}.java`

**Interfaces:**
- Consumes: Task 3 `BusinessException`, `CommonErrorCode`
- Produces:
  - `enum Module { TREASURY, WEALTH, COMPLIANCE, FATCA, WORKFLOW, REPORTS, SYSTEM }`
  - `enum PermissionLevel { NONE, VIEW, OPERATE, APPROVE, ADMIN; boolean atLeast(PermissionLevel required) }`（按 ordinal）
  - `record CurrentUser(String userId, String username, String name, List<String> roles, Map<Module, PermissionLevel> permissions) { PermissionLevel levelOf(Module m) /*缺省 NONE*/; String primaryRole(); static CurrentUser fromJwt(Jwt jwt) }`——claims：`sub`、`username`、`name`、`roles`(List)、`perms`(Map<String,String>)。
  - `CurrentUsers.current() -> CurrentUser`（从 `SecurityContextHolder` 的 `JwtAuthenticationToken`；无则抛 COM-4010）。
  - `@RequirePermission(module = Module.X, level = PermissionLevel.Y)`（方法级）+ `PermissionAspect`：不足抛 `BusinessException(CommonErrorCode.FORBIDDEN, …)`。
  - `RevocationKeys.revokedJti(String jti) -> "iam:revoked:" + jti`
  - `interface RevokedTokenChecker { boolean isRevoked(String jti); }`；`RedisRevokedTokenChecker(StringRedisTemplate)`。
  - `@ConfigurationProperties("bankace.security") BankaceSecurityProperties { String jwkSetUri; String issuer = "bankace-iam"; List<String> publicPaths = ["/actuator/health/**"]; }`
  - `ResourceServerAutoConfiguration`（`@ConditionalOnWebApplication(type=SERVLET)`，`@ConditionalOnMissingBean(SecurityFilterChain)`）：stateless；publicPaths permitAll，其余 authenticated；`JwtDecoder` = `NimbusJwtDecoder.withJwkSetUri(jwkSetUri)`，validator = 默认 + issuer + 吊销检查（`jti` 已吊销 → `OAuth2Error("invalid_token")`）；401/403 用 `ApiError` JSON 输出（COM-4010/COM-4030）。同时注册 `GlobalExceptionHandler`、`PermissionAspect`、`RedisRevokedTokenChecker`（`@ConditionalOnBean(StringRedisTemplate)`）。

- [ ] **Step 1: 写失败测试**

```java
@Test void levelsAreOrdered() {
  assertThat(PermissionLevel.APPROVE.atLeast(PermissionLevel.OPERATE)).isTrue();
  assertThat(PermissionLevel.VIEW.atLeast(PermissionLevel.OPERATE)).isFalse();
}
@Test void currentUserFromJwtDefaultsMissingModulesToNone() // perms={"TREASURY":"OPERATE"} → levelOf(TREASURY)==OPERATE, levelOf(COMPLIANCE)==NONE
// ResourceServerAutoConfigurationTest：@SpringBootTest(webEnvironment=MOCK) 最小应用 + 测试控制器 GET /secured（@RequirePermission(TREASURY, APPROVE)）
//   用测试 RSA 密钥 + MockWebServer 提供 JWKS，RevokedTokenChecker 用 @MockitoBean
@Test void resourceServerRejectsMissingToken()      // 401, $.code=="COM-4010"
@Test void resourceServerRejectsRevokedToken()      // jti 被标记吊销 → 401
@Test void resourceServerRejectsWrongIssuer()       // iss="evil" → 401
@Test void insufficientPermissionIs403()            // perms TREASURY=OPERATE → 403, $.code=="COM-4030"
@Test void approverPasses()                         // perms TREASURY=APPROVE → 200
```

- [ ] **Step 2: 运行确认失败**：`./mvnw -q -pl common-core test` → FAIL
- [ ] **Step 3: 实现**
- [ ] **Step 4: 运行通过**：`./mvnw -q -pl common-core test` → PASS
- [ ] **Step 5: Commit** `feat(common): 权限矩阵模型、@RequirePermission、资源服务器自动配置(JWKS+吊销)`

---

### Task 5: common-core —— Outbox 与消费幂等

**Files:**
- Create: `common-core/src/main/java/com/bankace/common/outbox/*.java`, `idempotency/IdempotentHandler.java`, `common-core/src/main/resources/db/common/V1_0_1__outbox_event.sql`, `V1_0_2__processed_event.sql`
- Test: `common-core/src/test/java/com/bankace/common/outbox/{OutboxIntegrationTest}.java`, `idempotency/IdempotentHandlerTest.java`（Testcontainers：postgres:16 + apache/kafka）

**Interfaces:**
- Consumes: Task 3 `EventEnvelope`, `EventJson`
- Produces:
  - 表 `outbox_event(id uuid pk, topic text, msg_key text, event_type text, payload jsonb, status text /*PENDING|SENT|FAILED*/, attempts int default 0, next_attempt_at timestamptz, created_at timestamptz, sent_at timestamptz, last_error text)`，索引 `(status, next_attempt_at)`。
  - 表 `processed_event(consumer text, event_id uuid, processed_at timestamptz, primary key(consumer, event_id))`。
  - `OutboxPublisher.publish(String topic, String key, EventEnvelope<?> envelope)`：`@Transactional(propagation = MANDATORY)`，用 `JdbcTemplate` 插入（id = envelope.eventId）。
  - `OutboxRelay.relayBatch() -> int`（已发送条数）：单事务内 `SELECT … WHERE status='PENDING' AND next_attempt_at<=now() ORDER BY created_at LIMIT :batch FOR UPDATE SKIP LOCKED`，逐条 `kafkaTemplate.send(topic,key,payloadJson).get(timeout)`；成功 → `SENT, sent_at`；失败 → `attempts+1`、`next_attempt_at = now + min(base·2^attempts, max)`、`last_error`；`attempts>=maxAttempts` → `FAILED` 并 `log.error`。`@Scheduled(fixedDelayString="${bankace.outbox.poll-interval:500ms}")` 调用。消息头附 `eventType`、`eventId`。
  - `@ConfigurationProperties("bankace.outbox") OutboxProperties { boolean enabled = true; int batchSize = 100; Duration pollInterval = 500ms; Duration backoffBase = 1s; Duration backoffMax = 5m; int maxAttempts = 10; Duration sendTimeout = 10s; }`
  - `OutboxAutoConfiguration`：`@ConditionalOnBean({JdbcTemplate, KafkaTemplate})` + `bankace.outbox.enabled`，启用调度。
  - `IdempotentHandler.handleOnce(String consumer, UUID eventId, Runnable action) -> boolean`：`@Transactional(propagation = MANDATORY)`；`INSERT … ON CONFLICT DO NOTHING`，影响 0 行 → 返回 false 不执行。

- [ ] **Step 1: 写失败测试**

```java
@Test void publishRequiresTransaction()                 // 无事务调用 publish → IllegalTransactionStateException
@Test void rolledBackTransactionLeavesNoOutboxRow()     // TransactionTemplate 内 publish 后抛异常 → count(*)==0
@Test void relayDeliversPendingRowToKafkaWithKey() {
  // publish 1 行(topic "t.test", key "FX-2026-1") → relayBatch()==1
  // KafkaConsumer 读到 1 条：key=="FX-2026-1"，header eventType=="DealBooked"，value 反序列化 eventId 相等
  // 行 status=="SENT"
}
@Test void relayKeepsRowPendingAndBacksOffWhenKafkaFails() // KafkaTemplate 用 @MockitoBean 让 send 返回失败 future
  // → relayBatch()==0，status=="PENDING"，attempts==1，next_attempt_at > now
@Test void relayMarksFailedAfterMaxAttempts()           // maxAttempts=2，连续失败两轮 → status=="FAILED"
@Test void handleOnceSkipsDuplicateEvent()              // 同 (consumer,eventId) 调两次：第一次 true 且 action 执行，第二次 false 且未执行
```

- [ ] **Step 2: 运行确认失败**：`sg docker -c './mvnw -q -pl common-core test'` → FAIL
- [ ] **Step 3: 实现**
- [ ] **Step 4: 运行通过**：同上 → PASS
- [ ] **Step 5: Commit** `feat(common): Transactional Outbox + 轮询 Relay + 消费幂等`

---

### Task 6: service-iam —— 数据模型、种子、登录与 JWKS

**Files:**
- Create: `service-iam/src/main/java/com/bankace/iam/**`（IamApplication、user/*、auth/{AuthController,AuthService,LoginLogEntity,LoginLogRepository,IamErrorCode}、jwt/*）、`service-iam/src/main/resources/application.yml`、`db/migration/V2__iam_schema.sql`、`V3__seed_iam.sql`
- Test: `service-iam/src/test/java/com/bankace/iam/{AbstractIamIT,auth/LoginIT,jwt/JwksIT}.java`、`src/test/resources/application.yml`

**Interfaces:**
- Consumes: Task 4 `Module`, `PermissionLevel`, 资源服务器自动配置（IAM 自身 `/me` 等也用它验签；`bankace.security.public-paths` 加 `/auth/login`, `/auth/refresh`, `/.well-known/jwks.json`）
- Produces:
  - 表：`iam_user(id varchar pk, emp_no, name, username unique, password_hash null, department, status /*ACTIVE|DISABLED*/, last_login_at)`、`iam_role(code pk, name)`、`iam_user_role(user_id, role_code)`、`iam_role_permission(role_code, module, level, pk(role_code,module))`、`iam_login_log(id bigserial, at, username, ip, user_agent, success bool, failure_reason)`。
  - 种子角色/矩阵（未列出的模块 = NONE）：`TRADER` 交易员{TREASURY:OPERATE}；`RISK_MANAGER` 风控经理{TREASURY:APPROVE, REPORTS:OPERATE}；`COMPLIANCE_OFFICER` 合规专员{COMPLIANCE:APPROVE, FATCA:APPROVE, WORKFLOW:APPROVE}；`RELATIONSHIP_MANAGER` 客户经理{WEALTH:OPERATE, REPORTS:VIEW}；`OPERATIONS` 运营专员{WORKFLOW:OPERATE, TREASURY:VIEW, WEALTH:VIEW}；`SYS_ADMIN` 系统管理员{全部 ADMIN}。
  - 种子用户（username/name/role/status）：`chenming`/陈明/TRADER/ACTIVE；`zhouli`/周丽/RISK_MANAGER/DISABLED；`liuyang`/刘洋/RISK_MANAGER/ACTIVE；`lina`/李娜/RELATIONSHIP_MANAGER/ACTIVE；`zhaomin`/赵敏/COMPLIANCE_OFFICER/ACTIVE；`demo_biz`/演示用户/SYS_ADMIN/ACTIVE。`password_hash` 种子为 NULL。
  - `DevPasswordInitializer`（`ApplicationRunner`）：`bankace.iam.initial-password` 有值时，把 `password_hash IS NULL` 的用户设为其 BCrypt 哈希。开发配置值 `Bankace@2026`（写入 `infra/nacos/config/service-iam.yaml` 与 README）。
  - `@ConfigurationProperties("bankace.iam.jwt") IamJwtProperties { Resource privateKey; Resource publicKey; String keyId; Duration accessTtl = 15m; String issuer = "bankace-iam"; }`
  - `JwtTokenService.issue(UserEntity user, List<String> roles, Map<Module,PermissionLevel> perms) -> IssuedToken(String token, String jti, Instant expiresAt)`（`NimbusJwtEncoder`，header `kid`，claims 按 spec §5.4）。
  - `GET /.well-known/jwks.json` → `{"keys":[{kty:RSA, kid, alg:RS256, use:sig, n, e}]}`。
  - `POST /auth/login` 请求 `{username, password}` → `{accessToken, refreshToken, tokenType:"Bearer", expiresIn}`（refresh 在 Task 7 实现，本任务先返回 `RefreshTokenStore.issue(userId)`，store 本任务一并建：Redis `iam:refresh:{token}` → userId，TTL 8h）。
  - `enum IamErrorCode implements ErrorCode { BAD_CREDENTIALS("IAM-1001",401), USER_DISABLED("IAM-1002",403), ACCOUNT_LOCKED("IAM-1003",423), INVALID_REFRESH_TOKEN("IAM-1004",401) }`
  - 每次登录写 `iam_login_log`（成功/失败及原因）。

- [ ] **Step 1: 写失败测试**（Testcontainers PG + Redis；测试 RSA 密钥在 `@DynamicPropertySource` 中生成到临时文件）

```java
@Test void loginIssuesRs256TokenWithPermissionClaims() {
  // POST /auth/login chenming/Bankace@2026 → 200
  // 解析 accessToken：header.alg=="RS256", kid==配置, iss=="bankace-iam", username=="chenming",
  // roles==["TRADER"], perms.TREASURY=="OPERATE", perms.COMPLIANCE 不存在或 "NONE", exp-iat==900s
}
@Test void wrongPasswordIs401AndLogged()        // $.code=="IAM-1001"; iam_login_log 最新一条 success=false
@Test void disabledUserCannotLogin()            // zhouli → 403 IAM-1002
@Test void jwksVerifiesIssuedToken()            // 用 GET /.well-known/jwks.json 构建 NimbusJwtDecoder 能解码登录令牌
@Test void seedMatrixMatchesSpec()              // 查 iam_role_permission：RISK_MANAGER/TREASURY==APPROVE，SYS_ADMIN 7 个模块均 ADMIN
```

- [ ] **Step 2: 运行确认失败**：`sg docker -c './mvnw -q -pl service-iam -am test'` → FAIL
- [ ] **Step 3: 实现**
- [ ] **Step 4: 运行通过**：同上 → PASS
- [ ] **Step 5: Commit** `feat(iam): 用户/角色/权限矩阵种子、登录签发 RS256 JWT、JWKS`

---

### Task 7: service-iam —— 刷新、登出吊销、锁定、/me 与权限矩阵

**Files:**
- Create: `service-iam/src/main/java/com/bankace/iam/auth/LoginAttemptGuard.java`, `me/MeController.java`, `me/PermissionMatrixController.java`
- Modify: `auth/AuthController.java`, `auth/AuthService.java`, `auth/RefreshTokenStore.java`
- Test: `service-iam/src/test/java/com/bankace/iam/auth/{RefreshLogoutIT,LockoutIT}.java`, `me/MeIT.java`

**Interfaces:**
- Consumes: Task 4 `RevocationKeys`, `CurrentUsers`, `@RequirePermission`；Task 6 `JwtTokenService`, `RefreshTokenStore`
- Produces:
  - `POST /auth/refresh {refreshToken}` → 新的 access + **新的** refresh（旧 refresh 立即作废）；无效 → IAM-1004。
  - `POST /auth/logout`（需认证）：Redis `SET iam:revoked:{jti} 1 EX <剩余有效秒数>`；删除请求体中的 refresh token（若提供）；204。
  - `LoginAttemptGuard`：Redis `iam:login-fail:{username}` 计数，TTL 15m；失败第 5 次后起锁定，锁定期内正确密码也返回 423 IAM-1003；成功登录清零。
  - `GET /me` → `{userId, username, name, roles, permissions:{MODULE:LEVEL…(7 个模块全列)}}`。
  - `GET /permission-matrix`（`@RequirePermission(SYSTEM, VIEW)`）→ `[{role, roleName, permissions:{MODULE:LEVEL}}]`。

- [ ] **Step 1: 写失败测试**

```java
@Test void refreshRotatesToken()            // 用 refresh 换新令牌 → 200；再用旧 refresh → 401 IAM-1004
@Test void logoutRevokesAccessToken()       // logout 后 Redis 存在 iam:revoked:{jti} 且 TTL>0；同一令牌 GET /me → 401
@Test void fiveFailuresLockAccount()        // 5 次错密码后，正确密码 → 423 IAM-1003
@Test void meReturnsAllSevenModules()       // chenming：permissions 7 个键，TREASURY=OPERATE，其余 NONE
@Test void permissionMatrixRequiresSystemView() // chenming → 403；demo_biz → 200 且含 6 个角色
```

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl service-iam -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(iam): refresh 轮换、登出吊销、失败锁定、/me 与权限矩阵`

---

### Task 8: gateway

**Files:**
- Create: `gateway/src/main/java/com/bankace/gateway/**`, `gateway/src/main/resources/application.yml`
- Test: `gateway/src/test/java/com/bankace/gateway/GatewayRoutingIT.java`（MockWebServer 充当下游与 JWKS，Testcontainers Redis）

**Interfaces:**
- Consumes: Task 4 `RevocationKeys`, `ApiError`
- Produces:
  - 路由（`spring.cloud.gateway.server.webflux.routes`）：`iam` `Path=/api/iam/**` → `lb://service-iam`，`treasury` `Path=/api/treasury/**` → `lb://service-treasury`；两者 `StripPrefix=2`，`CircuitBreaker(name=<id>, fallbackUri=forward:/fallback/<id>)`；Resilience4j TimeLimiter 5s。登录路由 `iam-login` `Path=/api/iam/auth/login`（order 更前）额外挂 `RequestRateLimiter`（Redis，`replenishRate=5, burstCapacity=10`，`KeyResolver` bean 名 `clientIpKeyResolver`）。
  - 安全：公开 `/api/iam/auth/login`, `/api/iam/auth/refresh`, `/api/iam/.well-known/jwks.json`, `/actuator/health/**`, `/fallback/**`；其余需 JWT（`NimbusReactiveJwtDecoder` + issuer 校验，jwk-set-uri 来自 `bankace.security.jwk-set-uri`）。`RevokedJtiWebFilter`：认证后检查 `ReactiveStringRedisTemplate.hasKey(RevocationKeys.revokedJti(jti))` → 401。401/403/503 体均为 `ApiError` JSON，码 `GW-4010`/`GW-4030`/`GW-5030`。
  - `RequestIdGlobalFilter`：缺 `X-Request-Id` 时生成 UUID，透传下游并写入响应头。`Authorization` 原样透传。

- [ ] **Step 1: 写失败测试**（测试 profile 用 `spring.cloud.discovery.enabled=false`，以静态 uri 覆盖两条路由指向 MockWebServer）

```java
@Test void unauthenticatedRequestIs401()       // GET /api/treasury/deals 无令牌 → 401, $.code=="GW-4010"
@Test void validTokenIsRoutedWithStrippedPathAndHeaders() // → 下游收到 path "/deals"，带 Authorization 与 X-Request-Id
@Test void revokedTokenIs401()                 // Redis 置 iam:revoked:{jti} → 401
@Test void loginIsPublic()                     // POST /api/iam/auth/login 无令牌 → 下游收到 "/auth/login"
@Test void downstreamDownReturns503Fallback()  // 下游关闭 → 503, $.code=="GW-5030"
@Test void loginIsRateLimited()                // 同 IP 连续 20 次登录 → 至少一次 429
```

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl gateway -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(gateway): 路由、JWT 验签+吊销、登录限流、熔断降级、请求 id`

---

### Task 9: service-treasury —— 骨架、Schema、参考数据种子与营业日历

**Files:**
- Create: `TreasuryApplication.java`, `TreasuryProperties.java`, `refdata/**`, `application.yml`, `db/migration/V2__treasury_schema.sql`, `V3__seed_treasury_refdata.sql`
- Test: `service-treasury/src/test/java/com/bankace/treasury/{AbstractTreasuryIT, refdata/BusinessCalendarIT, refdata/SeedDataIT}.java`

**Interfaces:**
- Produces:
  - `@ConfigurationProperties("bankace") TreasuryProperties { LocalDate businessDate; String ownBic = "BKACKZKA"; String baseCurrency = "USD"; BigDecimal contractThresholdUsd = 50000; }`
  - V2 全部表（一次建齐，后续任务只用）：`currency(code pk, decimals, usd_per numeric(20,10))`；`currency_pair(pair pk, base_ccy, term_ccy, mid numeric(20,8), pip numeric(20,8), one_side_pips int)`；`holiday(holiday_date, currency /*'*'=全部*/, name, pk(holiday_date,currency))`；`counterparty(code pk, name, bic, resident bool)`；`counterparty_balance(counterparty_code, currency, balance numeric(20,2), version bigint, pk)`；`nostro_account(currency pk, correspondent, account_no, balance numeric(20,2), version)`；`gl_account(code, currency, name, normal_side, pk(code,currency))`；`limit_line(id bigserial, level, ref_key, name, limit_amount, used_amount, version, unique(level,ref_key))`；`limit_usage(id, limit_id, deal_no, amount, usage_type /*CONSUME|RELEASE*/, created_at)`；`purpose_contract(contract_no pk, counterparty_code, purpose_code, purpose_name, status /*REGISTERED|VERIFIED|PENDING_DOCS*/, amount_usd, used_usd, version)`；`contract_deal_link(contract_no, deal_no, amount_usd, pk)`；`deal(...)`（字段见 Task 12 `DealEntity`）；`deal_audit(...)`；`journal_entry(id, deal_no, line_no, entry_date, account_code, account_name, currency, dc /*D|C*/, amount, memo)`；`position(currency pk, amount, version)`；`mt_message(ref pk, deal_no, msg_type, status /*PENDING_SEND*/, body text, created_at)`；`create sequence deal_no_seq`；并在 `spring.flyway.locations` 包含 `classpath:db/common`（outbox/processed_event）。
  - V3 种子：
    - currency：USD 2 1；EUR 2 1.085；GBP 2 1.265；CNY 2 0.13986；KZT 2 0.0021044。
    - currency_pair：EUR/USD 1.0850 0.0001 2；GBP/USD 1.2650 0.0001 2；USD/KZT 475.20 0.01 20；USD/CNY 7.1500 0.0001 10。
    - holiday（2026）：01-01 `*` 元旦；03-21、03-22、03-23 KZT Nauryz；05-01 KZT 劳动节；07-03 USD 美国独立日(observed)；12-25 USD/EUR/GBP 圣诞。
    - counterparty：`CITI_FX` Citi FX `CITIUS33` resident=true；`JPM_LDN` JP Morgan London `CHASGB2L` resident=false。balance：CITI_FX USD 5,000,000 / EUR 2,000,000；JPM_LDN USD 10,000,000 / EUR 5,000,000 / GBP 3,000,000。
    - nostro：USD 50,000,000；EUR 20,000,000；GBP 10,000,000；CNY 50,000,000；KZT 5,000,000,000（correspondent/account_no 取占位值）。
    - gl_account（每币种一行）：`1801` 头寸-{CCY}；`2101` 客户结算-{CCY}；`6011` 点差收入-FX（各 term 币种）。
    - limit_line（level/ref_key/name/limit/used）：GROUP/FX_ALL/全行外汇敞口/30,000,000/9,200,000；COUNTERPARTY/CITI_FX/Citi FX/8,000,000/2,400,000；COUNTERPARTY/JPM_LDN/JP Morgan/6,000,000/5,100,000；PRODUCT/SPOT/即期 Spot/12,000,000/3,200,000；PRODUCT/FORWARD/远期 Forward/10,000,000/4,600,000；PRODUCT/SWAP/掉期 Swap/8,000,000/2,100,000；TENOR/FWD_1Y_PLUS/1年以上远期/5,000,000/1,200,000。
    - purpose_contract：`SVC-2026-331`、CITI_FX、`120`、服务贸易付汇、VERIFIED、amount_usd 2,000,000、used_usd 0。
  - `BusinessCalendar.isBusinessDay(LocalDate d, String... currencies) -> boolean`（周末或任一币种/`*` 假日 → false）。

- [ ] **Step 1: 写失败测试**

```java
@Test void weekendsAndHolidaysAreNotBusinessDays() {
  assertThat(cal.isBusinessDay(LocalDate.of(2026,11,13),"EUR","USD")).isTrue();   // 周五
  assertThat(cal.isBusinessDay(LocalDate.of(2026,11,14),"EUR","USD")).isFalse();  // 周六
  assertThat(cal.isBusinessDay(LocalDate.of(2026,12,25),"USD","KZT")).isFalse();  // USD 圣诞
  assertThat(cal.isBusinessDay(LocalDate.of(2026,3,23),"EUR","USD")).isTrue();    // 仅 KZT 假日
  assertThat(cal.isBusinessDay(LocalDate.of(2026,3,23),"USD","KZT")).isFalse();
}
@Test void seedLimitsMatchSpec() // CITI_FX used 2,400,000 limit 8,000,000；GROUP/FX_ALL used 9,200,000
@Test void contextStartsWithFlywayIncludingOutboxTable() // information_schema 存在 outbox_event
```

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl service-treasury -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(treasury): 服务骨架、Schema、参考数据种子、营业日历`

---

### Task 10: service-treasury —— 定价引擎（纯函数）

**Files:**
- Create: `service-treasury/src/main/java/com/bankace/treasury/pricing/{Side,SpreadMethod,PricingRequest,PricingResult,PricingEngine}.java`
- Test: `service-treasury/src/test/java/com/bankace/treasury/pricing/PricingEngineTest.java`

**Interfaces:**
- Produces:
  - `enum Side { BUY, SELL }`（对手对基础货币）；`enum SpreadMethod { PIPS, PERCENT }`
  - `record PricingRequest(String baseCcy, String termCcy, BigDecimal mid, BigDecimal pip, int oneSidePips, Side side, BigDecimal notional, SpreadMethod method, BigDecimal spreadValue, BigDecimal baseUsdPer)`
  - `record PricingResult(BigDecimal mid, BigDecimal bid, BigDecimal offer, BigDecimal effectiveSpread, BigDecimal clientRate, BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal deviationPct, BigDecimal usdEquivalent)`
  - `PricingEngine.price(PricingRequest r) -> PricingResult`（无状态 `@Component`）：公式按 spec §5.6.2；汇率 scale 8；counterAmount、spreadIncome 按 term 币种 `Money.round`；usdEquivalent 按 USD 舍入；deviationPct = |client−mid|/mid×100，scale 4。

- [ ] **Step 1: 写失败测试**

```java
PricingRequest eurusd(Side s, SpreadMethod m, String v) {
  return new PricingRequest("EUR","USD",new BigDecimal("1.0850"),new BigDecimal("0.0001"),2,s,new BigDecimal("1000000"),m,new BigDecimal(v),new BigDecimal("1.085"));
}
@Test void case1BuyPipsMatchesSpec() {
  var r = engine.price(eurusd(Side.BUY, SpreadMethod.PIPS, "2"));
  assertThat(r.bid()).isEqualByComparingTo("1.0848");  assertThat(r.offer()).isEqualByComparingTo("1.0852");
  assertThat(r.effectiveSpread()).isEqualByComparingTo("0.0002");
  assertThat(r.clientRate()).isEqualByComparingTo("1.0854");
  assertThat(r.counterAmount()).isEqualByComparingTo("1085400.00");
  assertThat(r.spreadIncome()).isEqualByComparingTo("200.00");
  assertThat(r.usdEquivalent()).isEqualByComparingTo("1085000.00");
  assertThat(r.deviationPct()).isEqualByComparingTo("0.0369");
}
@Test void sellUsesBidMinusSpread()   // clientRate 1.0846, counterAmount 1084600.00, spreadIncome 200.00
@Test void percentMethod()            // spreadValue 0.02 → effectiveSpread 0.000217, BUY clientRate 1.085417
@Test void usdBasePairUsesNotionalAsUsdEquivalent() // USD/KZT，baseUsdPer 1，notional 100000 → usdEquivalent 100000.00
```

- [ ] **Step 2–4:** `./mvnw -q -pl service-treasury test -Dtest=PricingEngineTest` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(treasury): 点差定价引擎`

---

### Task 11: service-treasury —— 报价与成交前检查

**Files:**
- Create: `trading/{QuoteRequest,QuoteResponse,Quote,QuoteStore,QuoteService,QuoteController,CheckCode,CheckLevel,CheckResult,PreTradeChecker,TreasuryErrorCode}.java`, `limits/{LimitLevel,LimitLineEntity,LimitRepository}.java`, `contracts/{PurposeContractEntity,ContractRepository}.java`
- Test: `trading/PreTradeCheckerIT.java`, `trading/QuoteControllerIT.java`

**Interfaces:**
- Consumes: Task 9 refdata 仓储与 `BusinessCalendar`、`TreasuryProperties`；Task 10 `PricingEngine`；Task 4 `@RequirePermission`
- Produces:
  - `record QuoteRequest(@NotBlank String pair, @NotNull Side side, @NotNull BigDecimal notional, @NotNull SpreadMethod spreadMethod, @NotNull BigDecimal spreadValue, @NotBlank String counterpartyCode, @NotNull LocalDate valueDate, String contractNo)`；`String fingerprint()`（规范化后拼接所有字段，BigDecimal 用 `stripTrailingZeros().toPlainString()`）。
  - `enum CheckLevel { BLOCK, WARN }`；`enum CheckCode { NOTIONAL_NOT_POSITIVE, NOTIONAL_PRECISION, VALUE_DATE_IN_PAST, VALUE_DATE_NON_BUSINESS, INSUFFICIENT_BALANCE, LIMIT_EXCEEDED, CONTRACT_REQUIRED, DEVIATION_BLOCKED, QUOTE_EXPIRED, QUOTE_MISMATCH, DEVIATION_AUTH_REQUIRED, CONTRACT_BACKFILL, LIMIT_WARNING }`；`record CheckResult(CheckCode code, CheckLevel level, String message, Map<String,Object> details)`。
  - `PreTradeChecker.check(QuoteRequest req, PricingResult p) -> List<CheckResult>`（全部检查，不含报价两项）：
    - 名义 ≤0 BLOCK；名义小数位 > 基础币种小数位 BLOCK `NOTIONAL_PRECISION`；
    - 起息日 < businessDate BLOCK `VALUE_DATE_IN_PAST`；非营业日（base、term）BLOCK；
    - 对手支付币种余额（BUY→term 需 ≥ counterAmount；SELL→base 需 ≥ notional）不足 BLOCK；
    - 限额：GROUP/FX_ALL、COUNTERPARTY/{cp}、PRODUCT/SPOT 三层，`(used+usdEq)/limit` ≥1 BLOCK `LIMIT_EXCEEDED`，≥0.8 WARN `LIMIT_WARNING`；details 含 `{level, refKey, used, after, limit, ratio}`（ratio 百分比 scale 2）；
    - 合同：对手 resident 且 side=BUY 且 base≠USD 且 usdEq>50,000：未引用或合同非 REGISTERED/VERIFIED、对手不符、`amount_usd-used_usd < usdEq` → BLOCK `CONTRACT_REQUIRED`；满足 → WARN `CONTRACT_BACKFILL`；
    - 偏离 >5% BLOCK `DEVIATION_BLOCKED`；>0.5% WARN `DEVIATION_AUTH_REQUIRED`。
  - `PreTradeChecker.checkForApproval(DealEntity deal) -> List<CheckResult>`：基于成交已存字段重跑同一批 BLOCK 检查（不含报价项）。**Task 12 中补上此方法**（依赖 `DealEntity`），本任务先实现 `check`。
  - `record Quote(String quoteId, QuoteRequest request, PricingResult pricing, List<CheckResult> checks, Instant expiresAt)`；`QuoteStore { void save(Quote q, Duration ttl); Optional<Quote> take(String quoteId) /* Redis GETDEL，单次有效 */ }`，key `treasury:quote:{quoteId}`。
  - `POST /quotes`（`@RequirePermission(TREASURY, OPERATE)`）→ `QuoteResponse(quoteId, pair, side, notional, mid, bid, offer, effectiveSpread, clientRate, counterAmount, spreadIncome, deviationPct, usdEquivalent, checks, expiresAt)`；存在 BLOCK 时仍返回 200（带 checks），但**不**保存报价、`quoteId=null`（"无法取价"）。TTL 30s。
  - `enum TreasuryErrorCode implements ErrorCode { PRE_TRADE_BLOCKED("TRE-4221",422), WARNINGS_NOT_ACKNOWLEDGED("TRE-4222",422), DEVIATION_REASON_REQUIRED("TRE-4223",422), MAKER_CHECKER_VIOLATION("TRE-4031",403), DEAL_NOT_PENDING("TRE-4091",409), DEAL_NOT_FOUND("TRE-4041",404), UNKNOWN_REFERENCE("TRE-4001",400) }`（未知币种对/对手/合同 → TRE-4001）。

- [ ] **Step 1: 写失败测试**

```java
QuoteRequest case1() { return new QuoteRequest("EUR/USD", Side.BUY, new BigDecimal("1000000"), SpreadMethod.PIPS, new BigDecimal("2"), "CITI_FX", LocalDate.of(2026,11,13), "SVC-2026-331"); }
@Test void case1PassesWithContractBackfillWarningOnly() // checks 仅 [CONTRACT_BACKFILL/WARN]
@Test void residentBuyOver50kWithoutContractIsBlocked() // contractNo=null → CONTRACT_REQUIRED/BLOCK
@Test void nonResidentDoesNotNeedContract()            // JPM_LDN, contractNo=null, notional 100000 → 无 CONTRACT_* 项
@Test void valueDateInPastIsBlocked()                  // 2026-11-10 → VALUE_DATE_IN_PAST
@Test void termCurrencyHolidayIsBlocked()              // 2026-12-25 → VALUE_DATE_NON_BUSINESS
@Test void counterpartyLimitWarnsAt80AndBlocksAt100() // JPM_LDN 当前 5.1M/6M：EUR 名义 1 → WARN(85%)；名义 900000(≈976,500 USD) → BLOCK
@Test void insufficientCounterpartyBalanceIsBlocked() // CITI_FX BUY EUR 5,000,000(对价≈5.427M USD > 5M) → INSUFFICIENT_BALANCE（同时可能有其它项，断言包含）
@Test void deviationOver5PercentIsBlocked()           // PIPS 600 → DEVIATION_BLOCKED；PIPS 60 → DEVIATION_AUTH_REQUIRED
@Test void quoteEndpointReturnsPricingAndExpiry()    // 以 chenming 令牌 POST /quotes case1 → clientRate 1.0854、quoteId 非空、expiresAt≈now+30s
@Test void quoteWithBlockReturnsNoQuoteId()
@Test void quoteRequiresOperate()                     // 仅 TREASURY=VIEW 的令牌 → 403
```
（集成测试用 Task 4 的测试工具签发令牌：在 `AbstractTreasuryIT` 中生成 RSA 密钥、MockWebServer 提供 JWKS，提供 `String tokenFor(String username, Map<String,String> perms)`。）

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl service-treasury -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(treasury): 报价(30s 锁价)与成交前硬/软检查`

---

### Task 12: service-treasury —— 提交、驳回、审计与成交事件

**Files:**
- Create: `trading/{DealEntity,DealStatus,DealAuditEntity,DealRepository,DealAuditRepository,DealNumberGenerator,DealService,DealController}.java`, `trading/event/{DealSubmitted,DealRejected,DealBooked,DealEventPublisher}.java`
- Modify: `trading/PreTradeChecker.java`（加 `checkForApproval`）
- Test: `trading/DealSubmitRejectIT.java`

**Interfaces:**
- Consumes: Task 5 `OutboxPublisher`, `EventEnvelope`；Task 11 `QuoteStore`, `PreTradeChecker`
- Produces:
  - `enum DealStatus { PENDING_REVIEW, ACTIVE, REJECTED }`
  - `DealEntity`（表 `deal`）：`dealNo, product("SPOT"), side, pair, baseCcy, termCcy, notional, mid, bid, offer, spreadMethod, spreadValue, effectiveSpread, clientRate, counterAmount, spreadIncome, deviationPct, usdEquivalent, counterpartyCode, tradeDate, valueDate, book, contractNo, deviationReason, screeningResult("NOT_PERFORMED"), status, makerId, makerName, checkerId, checkerName, approvedAt, rejectReason, createdAt, @Version version`。
  - `DealAuditEntity`（表 `deal_audit`）：`id, dealNo, at, userId, userName, role, action /*SUBMIT|APPROVE|REJECT*/, comment`。
  - `DealNumberGenerator.next() -> String` = `"FX-" + businessDate.getYear() + "-" + nextval('deal_no_seq')`。
  - `record SubmitDealRequest(@NotBlank String quoteId, @Valid @NotNull QuoteRequest request, @NotNull BigDecimal clientRate, @NotBlank String book, String deviationReason, boolean acknowledgeWarnings)`
  - `DealService.submit(SubmitDealRequest, CurrentUser) -> DealEntity`（`@Transactional`）：`quoteStore.take` 为空 → TRE-4221 含 `QUOTE_EXPIRED`；指纹或 clientRate 不等 → `QUOTE_MISMATCH`；重跑 `check`；有 BLOCK → TRE-4221（details=checks）；有 WARN 且未 acknowledge → TRE-4222；含 `DEVIATION_AUTH_REQUIRED` 且 reason 空 → TRE-4223；保存 PENDING_REVIEW + 审计 SUBMIT + Outbox `DealSubmitted`。
  - `DealService.reject(String dealNo, String reason, CurrentUser)`：reason 必填(400)；checker≠maker（TRE-4031）；状态须 PENDING_REVIEW（TRE-4091）；→ REJECTED + 审计 + Outbox `DealRejected`。
  - `DealEventPublisher.submitted/rejected/booked(DealEntity [, BookingResult])` → `OutboxPublisher.publish("bankace.treasury.deal.v1", dealNo, EventEnvelope.of(type,"Deal",dealNo,"service-treasury",payload))`。
  - `record DealBooked(String dealNo, String product, Side side, String pair, BigDecimal notional, BigDecimal clientRate, BigDecimal counterAmount, BigDecimal spreadIncome, BigDecimal usdEquivalent, String counterpartyCode, LocalDate valueDate, String book, String contractNo, String makerId, String checkerId, Instant approvedAt, int journalLines, String mt300Ref)`；`DealSubmitted`/`DealRejected` 为其子集（dealNo、pair、side、notional、clientRate、counterpartyCode、makerId；Rejected 另加 checkerId、reason）。
  - `POST /deals`（OPERATE）→ 201 `DealView`；`POST /deals/{dealNo}/reject {reason}`（APPROVE）→ 200。`DealView` 为 DealEntity 字段 + `audit: List<DealAuditView>`。
  - `PreTradeChecker.checkForApproval(DealEntity deal) -> List<CheckResult>`。

- [ ] **Step 1: 写失败测试**

```java
@Test void submitCreatesPendingDealAuditAndOutbox() // 取价 → 提交(acknowledgeWarnings=true) → 201, dealNo 匹配 ^FX-2026-\d+$，status PENDING_REVIEW，
                                                    // deal_audit 1 条 SUBMIT，outbox_event 1 条 event_type=DealSubmitted msg_key=dealNo
@Test void quoteIsSingleUse()                       // 同一 quoteId 第二次提交 → 422 TRE-4221, details 含 QUOTE_EXPIRED；deal 表仅 1 行
@Test void tamperedElementsAreRejected()            // 改 notional 后提交 → QUOTE_MISMATCH
@Test void unacknowledgedWarningsAre422()           // acknowledgeWarnings=false → TRE-4222
@Test void deviationAuthNeedsReason()               // PIPS 60 无 reason → TRE-4223
@Test void makerCannotRejectOwnDeal()               // chenming 令牌(含 APPROVE) reject → 403 TRE-4031
@Test void rejectRequiresReasonAndPublishesEvent()  // liuyang 空 reason → 400；有 reason → REJECTED，outbox 有 DealRejected
@Test void rejectNonPendingIs409()
```

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl service-treasury -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(treasury): 成交提交/驳回、经办-复核分离、审计轨迹、DealSubmitted/DealRejected 事件`

---

### Task 13: service-treasury —— 批准与成交联动同事务级联

**Files:**
- Create: `limits/{LimitUsageEntity,LimitUsageRepository,LimitService}.java`, `accounting/{JournalEntryEntity,JournalEntryRepository,AccountingService}.java`, `clearing/{PositionEntity,PositionRepository,PositionService,NostroService,MtMessageEntity,MtMessageRepository,Mt300Builder,SwiftFormat}.java`, `contracts/{ContractDealLinkEntity,ContractService}.java`, `refdata/CounterpartyBalanceService.java`, `booking/{DealBookingService,BookingResult}.java`
- Modify: `trading/DealController.java`（加 approve）
- Test: `accounting/AccountingServiceTest.java`, `clearing/{Mt300BuilderTest,SwiftFormatTest}.java`, `booking/DealBookingIT.java`

**Interfaces:**
- Consumes: Task 12 `DealEntity`, `DealEventPublisher`, `PreTradeChecker.checkForApproval`；Task 11 `LimitRepository`, `ContractRepository`
- Produces:
  - `LimitService.consume(String dealNo, List<LimitKey> keys, BigDecimal usdEq)`：`record LimitKey(LimitLevel level, String refKey)`；按 id 升序 `PESSIMISTIC_WRITE` 加锁读取（固定顺序防死锁），任一层 `(used+usdEq)/limit >= 1` → 抛 `BusinessException(TRE-4221, details=[LIMIT_EXCEEDED…])`；否则 used += usdEq 并写 `limit_usage(CONSUME)`。即期 keys = GROUP/FX_ALL、COUNTERPARTY/{cp}、PRODUCT/SPOT。
  - `AccountingService.postFxSpot(DealEntity d) -> List<JournalEntryEntity>`：entry_date = businessDate；memo = `dealNo` + (`" · " + contractNo` 若有)；行序如下（P=1801 头寸，C=2101 客户结算，I=6011 点差收入，N=notional，A=counterAmount，S=spreadIncome）：
    - BUY：1 D P-base N；2 C C-base N；3 D C-term A；4 C P-term A−S；5 C I-term S
    - SELL：1 D C-base N；2 C P-base N；3 D P-term A+S；4 C C-term A；5 C I-term S
    - 写入前断言每币种借=贷，否则抛 `IllegalStateException`。
  - `PositionService.apply(DealEntity d)`、`NostroService.apply(DealEntity d)`：BUY：base −N、term +A；SELL：base +N、term −A（spec §5.6.1a）。
  - `CounterpartyBalanceService.apply(DealEntity d)`：BUY：对手 term −A、base +N；SELL 反之；不足抛 TRE-4221 `INSUFFICIENT_BALANCE`（锁行）。
  - `SwiftFormat.amount(BigDecimal) -> String`（无千分位，小数点为逗号，整数补尾逗号：`1085400` → `1085400,`，`200.5` → `200,5`）；`SwiftFormat.rate(BigDecimal)`（`1.0854` → `1,0854`）。
  - `Mt300Builder.build(DealEntity d, String ownBic, String cpBic) -> String`：块 `{1:F01{ownBic}XXXX0000000000}{2:I300{cpBic}XXXXN}{4:` … `-}`；块 4 依序：`:15A:`、`:20:{dealNo}`、`:22A:NEWT`、`:82A:{ownBic}`、`:87A:{cpBic}`、`:15B:`、`:30T:{tradeDate yyyyMMdd}`、`:30V:{valueDate yyyyMMdd}`、`:36:{rate}`、`:32B:{我行买入币种}{金额}`、`:33B:{我行卖出币种}{金额}`（BUY：32B=term A、33B=base N；SELL 反之），行分隔 `\r\n`。
  - `ContractService.consume(String contractNo, String dealNo, BigDecimal usdEq)`：锁行，`used_usd += usdEq`，插 `contract_deal_link`。
  - `DealBookingService.approve(String dealNo, String comment, CurrentUser checker) -> BookingResult`，`@Transactional`：`findByIdForUpdate`（PESSIMISTIC_WRITE；不存在 TRE-4041）→ 状态≠PENDING_REVIEW TRE-4091 → checker≠maker TRE-4031 → `checkForApproval` 有 BLOCK 则 TRE-4221 → limits → accounting → position → counterparty balance → nostro → MT300（ref `MT300-{dealNo}`，PENDING_SEND）→ contract（若有）→ deal ACTIVE、checker、approvedAt + 审计 APPROVE → `DealEventPublisher.booked`。`record BookingResult(String dealNo, int journalLines, String mt300Ref)`。
  - `POST /deals/{dealNo}/approve {comment?}`（APPROVE）→ 200 `{dealNo, journalLines, mt300Ref, message}`，message 形如「生成 5 条会计分录、MT300 报文 MT300-…，更新头寸与限额占用」。

- [ ] **Step 1: 写失败测试（单元）**

```java
@Test void buyCase1JournalHasFiveBalancedLines() // 断言 5 行 (dc,account,ccy,amount)：
  // (D,1801,EUR,1000000.00)(C,2101,EUR,1000000.00)(D,2101,USD,1085400.00)(C,1801,USD,1085200.00)(C,6011,USD,200.00)；memo 含 "SVC-2026-331"
@Test void sellJournalMirrors()                  // SELL 1.0846：(D,2101,EUR,1M)(C,1801,EUR,1M)(D,1801,USD,1084800)(C,2101,USD,1084600)(C,6011,USD,200)
@Test void swiftFormat()                         // amount(1085400)=="1085400,"；rate(1.0854)=="1,0854"
@Test void mt300Case1()                          // 含 ":32B:USD1085400,"、":33B:EUR1000000,"、":36:1,0854"、":82A:BKACKZKA"、":87A:CITIUS33"、":30V:20261113"
```

- [ ] **Step 2: 写失败测试（集成，DealBookingIT，Testcontainers 全新库）**

```java
@Test void approveCase1CascadesExactNumbers() {
  // chenming 取价+提交 case1 → liuyang approve → 200, journalLines==5, mt300Ref=="MT300-"+dealNo
  // journal_entry 5 行同上；position EUR == -1000000.00
  // limit used：FX_ALL 10285000.00、CITI_FX 3485000.00、SPOT 4285000.00；对应 ratio 34.28/43.56/35.71
  // nostro EUR 19000000.00、USD 51085400.00
  // counterparty_balance CITI_FX USD 3914600.00、EUR 3000000.00
  // purpose_contract used_usd 1085000.00，contract_deal_link 1 行
  // mt_message status PENDING_SEND；deal status ACTIVE、checker liuyang；deal_audit 含 APPROVE
  // outbox_event 有 DealBooked(key=dealNo)，payload.journalLines==5
}
@Test void failureMidCascadeRollsBackEverything()  // @MockitoSpyBean Mt300Builder 抛异常 → 500；
  // 无 journal_entry、limit used 不变、无 DealBooked outbox 行、deal 仍 PENDING_REVIEW
@Test void concurrentApproveSameDealBooksOnce()    // 两线程同时 approve 同一笔 → 一个 200、一个 409 TRE-4091；journal 仅 5 行
@Test void concurrentApprovalsCannotJointlyExceedLimit() // 用非居民 JPM_LDN、EUR 100,000（usdEq 108,500，避开合同额度干扰）；
  // 将 SPOT limit 设为 used+1.5×108,500，提交两笔、并发批准 → 恰一笔 422 LIMIT_EXCEEDED；SPOT used ≤ limit
@Test void makerCannotApproveOwnDeal()             // 403 TRE-4031
@Test void approveWithoutApprovePermissionIs403()  // TREASURY=OPERATE 的另一用户 → 403
@Test void relayPublishesDealBookedToKafka()       // 启用 Relay，批准后 KafkaConsumer 在 10s 内收到 key=dealNo、eventType=DealBooked
```

- [ ] **Step 3: 运行确认失败**：`sg docker -c './mvnw -q -pl service-treasury -am test'` → FAIL
- [ ] **Step 4: 实现**
- [ ] **Step 5: 运行通过**：同上 → PASS
- [ ] **Step 6: Commit** `feat(treasury): 复核批准与成交联动同事务级联(限额/分录/头寸/Nostro/MT300/合同/DealBooked)`

---

### Task 14: service-treasury —— 可下钻查询接口

**Files:**
- Create: `query/TreasuryQueryController.java`, `accounting/LedgerQueryService.java`
- Test: `query/TreasuryQueryIT.java`

**Interfaces:**
- Consumes: Task 12/13 仓储
- Produces（均 `@RequirePermission(TREASURY, VIEW)`）：
  - `GET /deals?status=` → `List<DealView>`；`GET /deals/{dealNo}` → `DealView`（含 audit、screeningResult、contractNo）
  - `GET /journal-entries?dealNo=&account=` → 行列表（按 dealNo, line_no 排序）
  - `GET /ledger/accounts` → `[{accountCode, accountName, currency, debit, credit, net}]`（net = debit − credit）
  - `GET /ledger/accounts/{code}/{ccy}/deals` → `[{dealNo, dc, amount}]`
  - `GET /positions`、`GET /nostro`、`GET /limits`（`[{level, refKey, name, limit, used, ratio}]`，ratio = used/limit×100 scale 2）、`GET /mt-messages?dealNo=`、`GET /contracts`（含关联 dealNo 列表）

- [ ] **Step 1: 写失败测试**

```java
@Test void drillDownFromLedgerToDeal() // 批准 case1 后：/ledger/accounts 中 (6011,USD) credit 200.00；
  // /ledger/accounts/6011/USD/deals 含该 dealNo；/journal-entries?dealNo= 返回 5 行
@Test void limitsShowRatios()          // CITI_FX ratio 43.56
@Test void viewPermissionRequired()    // perms 无 TREASURY → 403
```

- [ ] **Step 2–4:** `sg docker -c './mvnw -q -pl service-treasury -am test'` 先 FAIL 后 PASS
- [ ] **Step 5: Commit** `feat(treasury): dealNo 贯穿的下钻查询接口`

---

### Task 15: 端到端验收（经网关）+ README

**Files:**
- Create: `e2e-tests/pom.xml`, `e2e-tests/src/test/java/com/bankace/e2e/FxCase1E2ETest.java`, `scripts/run-local.sh`
- Modify: `pom.xml`（profile `e2e`）, `README.md`

**Interfaces:**
- Consumes: 运行中的 infra + 三个服务（gateway 8080）
- Produces:
  - `scripts/run-local.sh`：起 infra（`--wait`）→ 生成密钥（若无）→ 导入 Nacos 配置 → 后台启动三服务（日志写 `logs/*.log`，`logs/` 加 .gitignore）→ 轮询各 `/actuator/health` 至 UP。
  - `FxCase1E2ETest`（JDK HttpClient + Jackson + kafka-clients，仅走 `http://localhost:8080`）：读取批准**前后**的 limits/positions/nostro/contracts，断言**增量**（保证可重复运行），绝对值精确断言已由 Task 13 在全新库中覆盖。

- [ ] **Step 1: 写验收测试**

```java
@Test void fxCase1EndToEndThroughGateway() {
  // chenming 登录 → POST /api/treasury/quotes case1 → clientRate 1.0854, counterAmount 1085400, spreadIncome 200, usdEquivalent 1085000
  // POST /api/treasury/deals → PENDING_REVIEW
  // liuyang 登录 → POST /api/treasury/deals/{dealNo}/approve → journalLines 5
  // GET journal-entries?dealNo → 5 行且金额如 Task 13
  // 增量：EUR 头寸 −1,000,000；FX_ALL/CITI_FX/SPOT used 各 +1,085,000；nostro EUR −1,000,000、USD +1,085,400；SVC-2026-331 used +1,085,000
  // GET mt-messages?dealNo → body 含 ":32B:USD1085400," ":33B:EUR1000000," ":36:1,0854" ":87A:CITIUS33"
  // Kafka（localhost:9092，topic bankace.treasury.deal.v1）30s 内收到 key=dealNo、eventType=DealBooked
  // chenming 登出后用同一令牌 GET /api/treasury/deals → 401
}
```

- [ ] **Step 2: 起全栈**：`sg docker -c 'bash scripts/run-local.sh'` → 三服务 health UP
- [ ] **Step 3: 运行验收**：`sg docker -c './mvnw -q -Pe2e -pl e2e-tests -am test'` → PASS（连续运行两次均 PASS，验证可重复）
- [ ] **Step 4: 更新 README**：起 infra、导入配置、生成密钥、构建、启动、跑验收、Kafka UI(8090)/Nacos 控制台(18080) 地址、开发账号（chenming/liuyang/demo_biz，密码 `Bankace@2026`）。
- [ ] **Step 5: 全量回归**：`sg docker -c './mvnw -q verify'` → BUILD SUCCESS
- [ ] **Step 6: Commit** `test(e2e): FX 案例 1 经网关端到端验收；README 运行说明`
