package com.bankace.treasury.arch;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 守护六边形分层边界——违反即构建失败，防止业务层被分布式技术污染。
 */
@AnalyzeClasses(packages = "com.bankace.treasury")
public class LayeredArchitectureTest {

    /** 领域层：纯业务，不依赖任何框架。 */
    @ArchTest
    static final ArchRule domain_is_framework_free =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("org.springframework..", "feign..", "org.apache.kafka..");

    /** 领域层 + 应用层：禁止依赖分布式技术（Cloud/Feign/Kafka）。 */
    @ArchTest
    static final ArchRule business_is_free_of_distributed_tech =
            noClasses()
                    .that().resideInAnyPackage("..domain..", "..application..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.cloud..",
                            "org.springframework.kafka..",
                            "feign..",
                            "org.apache.kafka..");
}
