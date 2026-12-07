package com.bankace.iam.arch;

import com.bankace.common.arch.LayerRules;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** IAM 四层依赖守护：domain 纯 Java；application 不碰基础设施框架；不依赖其它服务。 */
class LayeredArchitectureTest {
    @Test
    void iamIsLayered() {
        LayerRules.assertLayered(
                new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("com.bankace.iam"),
                "com.bankace.iam", Set.of("com.bankace.treasury", "com.bankace.compliance"));
    }
}
