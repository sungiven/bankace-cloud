package com.bankace.iam.application.port;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.domain.permission.PermissionGrant;
import com.bankace.iam.domain.permission.Role;
import java.util.List;

/** 出站端口：角色与权限矩阵数据。 */
public interface RolePermissionRepository {
    /** 指定角色（非空）的全部授权行。 */
    List<PermissionGrant<Module, PermissionLevel>> grantsOf(List<String> roles);

    /** 全部角色，按编码升序。 */
    List<Role> allRoles();

    /** 全部授权行。 */
    List<PermissionGrant<Module, PermissionLevel>> allGrants();
}
