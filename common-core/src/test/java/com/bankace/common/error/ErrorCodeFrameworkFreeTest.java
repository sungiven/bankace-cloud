package com.bankace.common.error;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class ErrorCodeFrameworkFreeTest {

    @Test
    void errorCodeHasNoSpringDependency() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.bankace.common.error");
        noClasses().that().haveSimpleName("ErrorCode").or().haveSimpleName("BusinessException")
                .should().dependOnClassesThat().resideInAPackage("org.springframework..").check(classes);
    }
}
