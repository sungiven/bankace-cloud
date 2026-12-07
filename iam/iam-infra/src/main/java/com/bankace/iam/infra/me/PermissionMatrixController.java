package com.bankace.iam.infra.me;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.iam.infra.user.PermissionService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PermissionMatrixController {
    private final PermissionService permissions;

    public PermissionMatrixController(PermissionService permissions) {
        this.permissions = permissions;
    }

    @GetMapping("/permission-matrix")
    @RequirePermission(module = Module.SYSTEM, level = PermissionLevel.VIEW)
    public List<PermissionService.RoleMatrix> matrix() {
        return permissions.matrix();
    }
}
