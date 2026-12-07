package com.bankace.treasury;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.bankace.treasury.infra.TreasuryProperties;

/** 测试用启动类（infra 模块不含主类；主类在 apps/app-treasury）。 */
@SpringBootApplication
@EnableConfigurationProperties(TreasuryProperties.class)
public class TreasuryTestApplication {
}
