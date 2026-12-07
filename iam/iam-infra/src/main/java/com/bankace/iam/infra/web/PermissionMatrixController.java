package com.bankace.iam.infra.web;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.iam.application.permission.PermissionQueryService;
import com.bankace.iam.domain.permission.RoleMatrixRow;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PermissionMatrixController {
    private final PermissionQueryService permissions;

    public PermissionMatrixController(PermissionQueryService permissions) {
        this.permissions = permissions;
    }

    @GetMapping("/permission-matrix")
    @RequirePermission(module = Module.SYSTEM, level = PermissionLevel.VIEW)
    public List<RoleMatrixRow<Module, PermissionLevel>> matrix() {
        return permissions.matrix();
    }
}
