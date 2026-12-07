package com.bankace.treasury.infra;

import com.bankace.treasury.application.port.TreasuryParameters;
import com.bankace.treasury.domain.clearing.Mt300Builder;
import com.bankace.treasury.domain.pricing.PricingEngine;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 把纯 Java 的领域对象注册为 Bean，并把 {@link TreasuryProperties} 适配为应用层端口 {@link TreasuryParameters}
 * （每次调用读取属性当前值，配置刷新后即生效）。
 * <p>{@link TreasuryProperties} 在此启用：装配方（单体启动类）无需引用 treasury 的内部类型（Modulith 模块边界）。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TreasuryProperties.class)
public class TreasuryDomainConfig {
    @Bean
    PricingEngine pricingEngine() {
        return new PricingEngine();
    }

    @Bean
    Mt300Builder mt300Builder() {
        return new Mt300Builder();
    }

    @Bean
    TreasuryParameters treasuryParameters(TreasuryProperties props) {
        return new TreasuryParameters() {
            @Override
            public LocalDate businessDate() {
                return props.getBusinessDate();
            }

            @Override
            public String baseCurrency() {
                return props.getBaseCurrency();
            }

            @Override
            public BigDecimal contractThresholdUsd() {
                return props.getContractThresholdUsd();
            }

            @Override
            public String ownBic() {
                return props.getOwnBic();
            }
        };
    }
}
