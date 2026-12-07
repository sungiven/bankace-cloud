package com.bankace.iam.domain.permission;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PermissionMatrixTest {
    private final PermissionMatrix<Module, PermissionLevel> matrix =
            new PermissionMatrix<>(Module.class, PermissionLevel.NONE);

    private static PermissionGrant<Module, PermissionLevel> g(String role, Module m, PermissionLevel l) {
        return new PermissionGrant<>(role, m, l);
    }

    @Test
    void multipleRolesTakeHighestLevelPerModule() {
        Map<Module, PermissionLevel> eff = matrix.effective(List.of(
                g("TRADER", Module.TREASURY, PermissionLevel.OPERATE),
                g("RISK_MANAGER", Module.TREASURY, PermissionLevel.APPROVE),
                g("TRADER", Module.REPORTS, PermissionLevel.VIEW),
                g("RISK_MANAGER", Module.REPORTS, PermissionLevel.VIEW)));
        assertThat(eff).containsExactly(
                Map.entry(Module.TREASURY, PermissionLevel.APPROVE),
                Map.entry(Module.REPORTS, PermissionLevel.VIEW));
    }

    @Test
    void highestWinsRegardlessOfOrder() {
        Map<Module, PermissionLevel> eff = matrix.effective(List.of(
                g("A", Module.SYSTEM, PermissionLevel.ADMIN),
                g("B", Module.SYSTEM, PermissionLevel.VIEW)));
        assertThat(eff).containsExactly(Map.entry(Module.SYSTEM, PermissionLevel.ADMIN));
    }

    @Test
    void effectiveOmitsNoneLevels() {
        Map<Module, PermissionLevel> eff = matrix.effective(List.of(
                g("TRADER", Module.COMPLIANCE, PermissionLevel.NONE),
                g("TRADER", Module.TREASURY, PermissionLevel.OPERATE)));
        assertThat(eff).containsOnlyKeys(Module.TREASURY);
    }

    @Test
    void effectiveOfNoGrantsIsEmpty() {
        assertThat(matrix.effective(List.of())).isEmpty();
    }

    @Test
    void fullRowListsAllModulesDefaultingToNone() {
        Map<Module, PermissionLevel> row = matrix.fullRow(Map.of(Module.TREASURY, PermissionLevel.OPERATE));
        assertThat(row).hasSize(Module.values().length);
        assertThat(row.keySet()).containsExactly(Module.values());
        assertThat(row.get(Module.TREASURY)).isEqualTo(PermissionLevel.OPERATE);
        assertThat(row.get(Module.WEALTH)).isEqualTo(PermissionLevel.NONE);
    }

    @Test
    void roleMatrixKeepsRoleOrderListsAllModulesAndIgnoresUnknownRoles() {
        List<RoleMatrixRow<Module, PermissionLevel>> rows = matrix.roleMatrix(
                List.of(new Role("AUDITOR", "审计"), new Role("TRADER", "交易员")),
                List.of(g("TRADER", Module.TREASURY, PermissionLevel.OPERATE),
                        g("AUDITOR", Module.REPORTS, PermissionLevel.VIEW),
                        g("GHOST", Module.SYSTEM, PermissionLevel.ADMIN)));
        assertThat(rows).extracting(RoleMatrixRow::role).containsExactly("AUDITOR", "TRADER");
        RoleMatrixRow<Module, PermissionLevel> trader = rows.get(1);
        assertThat(trader.roleName()).isEqualTo("交易员");
        assertThat(trader.permissions()).hasSize(7);
        assertThat(trader.permissions().get(Module.TREASURY)).isEqualTo(PermissionLevel.OPERATE);
        assertThat(trader.permissions().get(Module.SYSTEM)).isEqualTo(PermissionLevel.NONE);
        assertThat(rows.get(0).permissions().get(Module.REPORTS)).isEqualTo(PermissionLevel.VIEW);
    }
}
