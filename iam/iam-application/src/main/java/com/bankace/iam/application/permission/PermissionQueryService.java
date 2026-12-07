package com.bankace.iam.application.permission;

import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.application.port.RolePermissionRepository;
import com.bankace.iam.domain.permission.PermissionMatrix;
import com.bankace.iam.domain.permission.RoleMatrixRow;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 用例：查询有效权限、当前用户、权限矩阵。多角色时同一模块取最高等级。 */
@Service
public class PermissionQueryService {
    static final PermissionMatrix<Module, PermissionLevel> MATRIX =
            new PermissionMatrix<>(Module.class, PermissionLevel.NONE);

    private final RolePermissionRepository repo;

    public PermissionQueryService(RolePermissionRepository repo) {
        this.repo = repo;
    }

    /** 只返回等级高于 NONE 的模块（未列出 = NONE）。 */
    public Map<Module, PermissionLevel> effectivePermissions(List<String> roles) {
        if (roles.isEmpty()) {
            return new EnumMap<>(Module.class);
        }
        return MATRIX.effective(repo.grantsOf(roles));
    }

    /** 当前用户：权限列出全部 7 个模块（缺省 NONE）。 */
    public CurrentUserView currentUser(CurrentUser u) {
        return new CurrentUserView(u.userId(), u.username(), u.name(), u.roles(), MATRIX.fullRow(u.permissions()));
    }

    /** 全部角色的完整矩阵（7 个模块全列，缺省 NONE）。 */
    public List<RoleMatrixRow<Module, PermissionLevel>> matrix() {
        return MATRIX.roleMatrix(repo.allRoles(), repo.allGrants());
    }
}
