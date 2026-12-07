package com.bankace.iam.application.permission;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.application.port.RolePermissionRepository;
import com.bankace.iam.domain.permission.PermissionGrant;
import com.bankace.iam.domain.permission.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PermissionQueryServiceTest {
    private final List<List<String>> grantQueries = new ArrayList<>();

    private final RolePermissionRepository repo = new RolePermissionRepository() {
        @Override public List<PermissionGrant<Module, PermissionLevel>> grantsOf(List<String> roles) {
            grantQueries.add(roles);
            return allGrants().stream().filter(g -> roles.contains(g.role())).toList();
        }

        @Override public List<Role> allRoles() {
            return List.of(new Role("SYS_ADMIN", "系统管理员"), new Role("TRADER", "交易员"));
        }

        @Override public List<PermissionGrant<Module, PermissionLevel>> allGrants() {
            return List.of(new PermissionGrant<>("TRADER", Module.TREASURY, PermissionLevel.OPERATE),
                    new PermissionGrant<>("SYS_ADMIN", Module.SYSTEM, PermissionLevel.ADMIN));
        }
    };

    private final PermissionQueryService service = new PermissionQueryService(repo);

    @Test
    void noRolesMeansNoPermissionsWithoutQuery() {
        assertThat(service.effectivePermissions(List.of())).isEmpty();
        assertThat(grantQueries).isEmpty();
    }

    @Test
    void effectivePermissionsMergeRoles() {
        assertThat(service.effectivePermissions(List.of("SYS_ADMIN", "TRADER")))
                .containsEntry(Module.TREASURY, PermissionLevel.OPERATE)
                .containsEntry(Module.SYSTEM, PermissionLevel.ADMIN)
                .hasSize(2);
    }

    @Test
    void currentUserListsAllSevenModules() {
        CurrentUser u = new CurrentUser("U-1", "chenming", "陈明", List.of("TRADER"),
                Map.of(Module.TREASURY, PermissionLevel.OPERATE));
        CurrentUserView v = service.currentUser(u);
        assertThat(v.userId()).isEqualTo("U-1");
        assertThat(v.roles()).containsExactly("TRADER");
        assertThat(v.permissions()).hasSize(7).containsEntry(Module.TREASURY, PermissionLevel.OPERATE)
                .containsEntry(Module.SYSTEM, PermissionLevel.NONE);
    }

    @Test
    void matrixListsEveryRoleWithAllModules() {
        var rows = service.matrix();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).role()).isEqualTo("TRADER");
        assertThat(rows.get(1).permissions()).hasSize(7).containsEntry(Module.TREASURY, PermissionLevel.OPERATE);
    }
}
