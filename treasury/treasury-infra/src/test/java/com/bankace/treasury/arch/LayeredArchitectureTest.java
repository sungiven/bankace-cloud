package com.bankace.treasury.arch;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.arch.LayerRules;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Treasury 四层依赖守护：domain 纯 Java；application 不碰基础设施框架；不依赖其它服务。 */
class LayeredArchitectureTest {
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.bankace.treasury");

    @Test
    void layersAreNotEmpty() {
        // 防空转：各层确有类被导入，规则才有意义
        assertThat(CLASSES.stream().filter(c -> c.getPackageName().startsWith("com.bankace.treasury.domain")))
                .isNotEmpty();
        assertThat(CLASSES.stream().filter(c -> c.getPackageName().startsWith("com.bankace.treasury.application")))
                .isNotEmpty();
    }

    @Test
    void treasuryIsLayered() {
        LayerRules.assertLayered(CLASSES, "com.bankace.treasury",
                Set.of("com.bankace.iam", "com.bankace.compliance"));
    }
}
