package com.bankace.compliance.infra;

import com.bankace.compliance.domain.rule.FrequencyRule;
import com.bankace.compliance.domain.rule.LargeAmountRule;
import com.bankace.compliance.domain.rule.MonitoringRule;
import com.bankace.compliance.domain.rule.RoundAmountRule;
import com.bankace.compliance.domain.rule.StructuringRule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 把纯 Java 的领域规则实现注册为 Bean，供应用层的 {@code MonitoringService} 按编码装配。 */
@Configuration(proxyBeanMethods = false)
public class ComplianceRulesConfig {
    @Bean
    MonitoringRule largeAmountRule() {
        return new LargeAmountRule();
    }

    @Bean
    MonitoringRule structuringRule() {
        return new StructuringRule();
    }

    @Bean
    MonitoringRule frequencyRule() {
        return new FrequencyRule();
    }

    @Bean
    MonitoringRule roundAmountRule() {
        return new RoundAmountRule();
    }
}
