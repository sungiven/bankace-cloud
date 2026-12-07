package com.bankace.iam.infra.web;

import com.bankace.common.security.CurrentUsers;
import com.bankace.iam.application.permission.CurrentUserView;
import com.bankace.iam.application.permission.PermissionQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {
    private final PermissionQueryService permissions;

    public MeController(PermissionQueryService permissions) {
        this.permissions = permissions;
    }

    @GetMapping("/me")
    public CurrentUserView me() {
        return permissions.currentUser(CurrentUsers.current());
    }
}
