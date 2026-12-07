package com.bankace;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 单体形态启动类：IAM + Treasury + Compliance 同进程。跨上下文事件经 Modulith 进程内投递
 * （{@code @Async @TransactionalEventListener}，JDBC 登记表在 {@code platform} schema），
 * 定时补投见 {@link com.bankace.monolith.IncompletePublicationResubmitter}。
 * <p>放在 {@code com.bankace} 根包：Modulith 以其直接子包为模块（iam / treasury / compliance / common / contracts /
 * monolith），JPA 实体与仓储的自动配置包也以此为根。组件扫描<b>不含</b> {@code com.bankace.common}：
 * 那里是自动配置（经 AutoConfiguration.imports 按序加载），被扫描到的嵌套条件配置会在 JdbcTemplate 等
 * 自动配置之前求值而失效。
 */
@SpringBootApplication(scanBasePackages = {
        "com.bankace.iam", "com.bankace.treasury", "com.bankace.compliance", "com.bankace.monolith"})
@EnableAsync
@EnableScheduling
public class BankaceMonolithApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankaceMonolithApplication.class, args);
    }
}
