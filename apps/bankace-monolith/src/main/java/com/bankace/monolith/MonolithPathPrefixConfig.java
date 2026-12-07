package com.bankace.monolith;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 单体的路径前缀：按控制器所在包加 {@code /api/<svc>}，与微服务形态下网关 {@code StripPrefix=2} 的效果一致，
 * 两种形态对外路径完全相同（控制器本身不感知形态）。
 */
@Configuration(proxyBeanMethods = false)
public class MonolithPathPrefixConfig implements WebMvcConfigurer {

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix("/api/iam", HandlerTypePredicate.forBasePackage("com.bankace.iam"));
        configurer.addPathPrefix("/api/treasury", HandlerTypePredicate.forBasePackage("com.bankace.treasury"));
        configurer.addPathPrefix("/api/compliance", HandlerTypePredicate.forBasePackage("com.bankace.compliance"));
    }
}
