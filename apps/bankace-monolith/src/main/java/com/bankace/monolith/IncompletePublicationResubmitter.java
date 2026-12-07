package com.bankace.monolith;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 单体形态的定时补投：进程内监听器遇基础设施故障时原样抛出，Modulith 登记表中的发布保持未完成；
 * 本任务按 {@code bankace.events.resubmit-interval}（默认 30s）周期重投<b>早于该间隔</b>的未完成发布。
 * 只投"足够老"的发布，避免把仍在异步投递中（含监听器内部有限重试）的事件并发重投一次。
 * 重启时的补投由 {@code spring.modulith.events.republish-outstanding-events-on-restart} 负责。
 */
@Component
public class IncompletePublicationResubmitter {
    private static final Logger log = LoggerFactory.getLogger(IncompletePublicationResubmitter.class);

    private final IncompleteEventPublications publications;
    private final Duration olderThan;

    public IncompletePublicationResubmitter(IncompleteEventPublications publications,
            @Value("${bankace.events.resubmit-interval:30s}") Duration olderThan) {
        this.publications = publications;
        this.olderThan = olderThan;
    }

    /** 调度周期默认即 resubmit-interval；{@code bankace.events.resubmit-period} 仅供测试单独拉长周期。 */
    @Scheduled(fixedDelayString = "${bankace.events.resubmit-period:${bankace.events.resubmit-interval:30s}}",
            initialDelayString = "${bankace.events.resubmit-period:${bankace.events.resubmit-interval:30s}}")
    void scheduled() {
        try {
            resubmit();
        } catch (RuntimeException e) {
            // 登记表本身不可用（库断连等）：记日志，下个周期再试，不让调度线程退出
            log.warn("未完成事件发布补投失败，下个周期重试: {}", e.toString());
        }
    }

    /** 重投早于间隔的未完成发布（重投为异步投递，本方法不等待投递结果）。 */
    public void resubmit() {
        publications.resubmitIncompletePublicationsOlderThan(olderThan);
    }
}
