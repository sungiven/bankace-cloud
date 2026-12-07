package com.bankace.common.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 服务四层依赖规则（domain / application / infra）。每个服务在 infra 模块的测试里调用一次 {@link #assertLayered}。
 *
 * <ul>
 *   <li>{@code <svc>.domain..} 只依赖 {@code java..}、本服务 domain、{@code com.bankace.common.money..}、
 *       {@code com.bankace.common.error..}、{@code com.bankace.contracts..}；</li>
 *   <li>{@code <svc>.application..} 不依赖 Spring Cloud / Kafka / Spring Data / Spring Web / Spring Security /
 *       JPA / Feign / Alibaba，也不依赖本服务 infra；</li>
 *   <li>本服务任何类不依赖 {@code otherServicePackages} 下的类（跨上下文只经事件契约）。</li>
 * </ul>
 * 所有规则 {@code allowEmptyShould(true)}：某层暂时为空时不算失败。
 */
public final class LayerRules {
    private LayerRules() {}

    /** 违反任一规则时抛出 {@link AssertionError}（汇总全部违规）。 */
    public static void assertLayered(JavaClasses classes, String servicePackage, Set<String> otherServicePackages) {
        String domain = servicePackage + ".domain..";
        String application = servicePackage + ".application..";
        String infra = servicePackage + ".infra..";

        List<ArchRule> rules = new ArrayList<>();
        rules.add(classes().that().resideInAPackage(domain)
                .should().onlyDependOnClassesThat().resideInAnyPackage(
                        "java..", domain, "com.bankace.common.money..", "com.bankace.common.error..",
                        "com.bankace.contracts..")
                .allowEmptyShould(true));
        rules.add(noClasses().that().resideInAPackage(application)
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.cloud..", "org.springframework.kafka..", "org.apache.kafka..",
                        "org.springframework.data..", "org.springframework.web..", "org.springframework.security..",
                        "jakarta.persistence..", "feign..", "com.alibaba..", infra)
                .allowEmptyShould(true));
        if (!otherServicePackages.isEmpty()) {
            String[] others = otherServicePackages.stream().map(p -> p + "..").toArray(String[]::new);
            rules.add(noClasses().that().resideInAPackage(servicePackage + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(others)
                    .allowEmptyShould(true));
        }

        CompositeArchRule composite = CompositeArchRule.of(rules.get(0));
        for (ArchRule r : rules.subList(1, rules.size())) {
            composite = composite.and(r);
        }
        composite.check(classes);
    }
}
