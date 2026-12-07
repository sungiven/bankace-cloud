package com.bankace.common.consumer;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 事件消费侧配置（前缀 {@code bankace.consumer}）。默认关闭；开启后为 Boot 默认监听容器工厂挂上
 * 指数退避重试 + 死信的错误处理器，以及 traceId → MDC 的拦截器。
 * 默认退避：1s 起、×2、单次封顶 10s、累计退避约 60s 后转死信。
 */
@ConfigurationProperties("bankace.consumer")
public class ConsumerProperties {
    private boolean enabled = false;
    private final Backoff backoff = new Backoff();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public Backoff getBackoff() { return backoff; }

    public static class Backoff {
        private Duration initial = Duration.ofSeconds(1);
        private double multiplier = 2.0;
        private Duration maxInterval = Duration.ofSeconds(10);
        private Duration maxElapsed = Duration.ofSeconds(60);

        public Duration getInitial() { return initial; }
        public void setInitial(Duration initial) { this.initial = initial; }
        public double getMultiplier() { return multiplier; }
        public void setMultiplier(double multiplier) { this.multiplier = multiplier; }
        public Duration getMaxInterval() { return maxInterval; }
        public void setMaxInterval(Duration maxInterval) { this.maxInterval = maxInterval; }
        public Duration getMaxElapsed() { return maxElapsed; }
        public void setMaxElapsed(Duration maxElapsed) { this.maxElapsed = maxElapsed; }
    }
}
