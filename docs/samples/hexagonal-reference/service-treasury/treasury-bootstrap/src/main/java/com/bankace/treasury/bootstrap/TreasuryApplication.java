package com.bankace.treasury.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 资金业务服务启动入口。
 * 扫描整个 com.bankace.treasury：业务模块的 @Service 与 infra 的条件适配器按 app.topology 装配。
 */
@SpringBootApplication(scanBasePackages = "com.bankace.treasury")
public class TreasuryApplication {
    public static void main(String[] args) {
        SpringApplication.run(TreasuryApplication.class, args);
    }
}
