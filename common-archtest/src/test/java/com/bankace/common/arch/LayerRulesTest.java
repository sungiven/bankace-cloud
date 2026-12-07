package com.bankace.common.arch;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LayerRulesTest {
    private static final String P = "com.bankace.common.arch.fixture.";
    private static final Set<String> OTHERS = Set.of(P + "othersvc");

    private static void assertLayered(String svc) {
        JavaClasses classes = new ClassFileImporter().importPackages(P + svc);
        LayerRules.assertLayered(classes, P + svc, OTHERS);
    }

    @Test
    void compliantServicePasses() {
        assertThatCode(() -> assertLayered("good")).doesNotThrowAnyException();
    }

    @Test
    void emptyServicePassesBecauseEmptyShouldIsAllowed() {
        assertThatCode(() -> assertLayered("nosuchservice")).doesNotThrowAnyException();
    }

    @Test
    void domainWithJpaAnnotationsFails() {
        assertThatThrownBy(() -> assertLayered("jpadomain"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("jakarta.persistence");
    }

    @Test
    void domainDependingOnOwnInfraFails() {
        assertThatThrownBy(() -> assertLayered("domaintoinfra"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("domaintoinfra.infra.Adapter");
    }

    @Test
    void applicationDependingOnOwnInfraFails() {
        assertThatThrownBy(() -> assertLayered("appinfra"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("appinfra.infra.Adapter");
    }

    @Test
    void applicationDependingOnJpaFails() {
        assertThatThrownBy(() -> assertLayered("appjpa"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("jakarta.persistence.EntityManager");
    }

    @Test
    void dependencyOnOtherServiceFails() {
        assertThatThrownBy(() -> assertLayered("cross"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("othersvc.domain.Foreign");
    }
}
