package com.bankace.compliance.infra.event;

import java.time.Duration;

/** 进程内投递重试之间的等待（可注入：生产为 {@link ThreadRetrySleeper}，测试可记录而不真等）。 */
@FunctionalInterface
public interface RetrySleeper {
    void sleep(Duration delay) throws InterruptedException;
}
