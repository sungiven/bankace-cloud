package com.bankace;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * 单体的模块边界（Spring Modulith）：{@code iam}、{@code treasury}、{@code compliance} 互不引用内部类型，
 * 跨上下文只经 {@code com.bankace.contracts}（事件契约）协作；{@code com.bankace.common} 与
 * {@code com.bankace.contracts} 以 {@code @ApplicationModule(type = OPEN)} 声明为共享模块。
 */
class ModulithStructureTest {

    @Test
    void verifiesModuleStructure() {
        ApplicationModules.of(BankaceMonolithApplication.class).verify();
    }
}
