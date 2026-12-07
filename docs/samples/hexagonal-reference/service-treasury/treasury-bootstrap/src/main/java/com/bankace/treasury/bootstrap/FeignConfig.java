package com.bankace.treasury.bootstrap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/**
 * 仅在分布式形态下启用 Feign 客户端扫描；单体形态完全不加载，保持干净。
 */
@Configuration
@ConditionalOnProperty(name = "app.topology", havingValue = "distributed")
@EnableFeignClients(basePackages = "com.bankace.treasury.infra.distributed")
public class FeignConfig {
}
