package com.bankace.common.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Outbox 配置。默认退避 1s 起翻倍、封顶 5m，maxAttempts=300（封顶后约 24 小时）以容忍长时间 Kafka 停机；
 * 由于队头阻塞，只有每个 key 的队头行累计 attempts。超限后行变为 FAILED 并 log.error，且阻塞同 key 后续事件。
 * 运维恢复：
 * <pre>UPDATE &lt;schema&gt;.outbox_event SET status='PENDING', attempts=0, next_attempt_at=now()
 *  WHERE status='FAILED' AND topic=? AND msg_key=?;</pre>
 */
@ConfigurationProperties("bankace.outbox")
public class OutboxProperties {
    private boolean enabled = true;
    /** outbox_event 所在 schema（须匹配 {@code [a-z_]+}）；启用 outbox 时必填。 */
    private String schema;
    private int batchSize = 100;
    private Duration pollInterval = Duration.ofMillis(500);
    private Duration backoffBase = Duration.ofSeconds(1);
    private Duration backoffMax = Duration.ofMinutes(5);
    private int maxAttempts = 300;
    private Duration sendTimeout = Duration.ofSeconds(10);

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getSchema() { return schema; }
    public void setSchema(String schema) { this.schema = schema; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    public Duration getPollInterval() { return pollInterval; }
    public void setPollInterval(Duration pollInterval) { this.pollInterval = pollInterval; }
    public Duration getBackoffBase() { return backoffBase; }
    public void setBackoffBase(Duration backoffBase) { this.backoffBase = backoffBase; }
    public Duration getBackoffMax() { return backoffMax; }
    public void setBackoffMax(Duration backoffMax) { this.backoffMax = backoffMax; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public Duration getSendTimeout() { return sendTimeout; }
    public void setSendTimeout(Duration sendTimeout) { this.sendTimeout = sendTimeout; }
}
