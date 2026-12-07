package com.bankace.compliance.infra.event;

import java.time.Duration;
import org.springframework.stereotype.Component;

/** 默认等待实现：{@link Thread#sleep}。 */
@Component
public class ThreadRetrySleeper implements RetrySleeper {
    @Override
    public void sleep(Duration delay) throws InterruptedException {
        Thread.sleep(delay.toMillis());
    }
}
