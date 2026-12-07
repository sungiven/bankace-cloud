package com.bankace.iam.infra.me;

import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.infra.user.PermissionService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {
    public record MeResponse(String userId, String username, String name, List<String> roles,
                             Map<Module, PermissionLevel> permissions) {}

    @GetMapping("/me")
    public MeResponse me() {
        CurrentUser u = CurrentUsers.current();
        Map<Module, PermissionLevel> perms = PermissionService.allNone();
        perms.putAll(u.permissions());
        return new MeResponse(u.userId(), u.username(), u.name(), u.roles(), perms);
    }
}
