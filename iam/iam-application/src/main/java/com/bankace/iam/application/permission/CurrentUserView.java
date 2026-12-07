package com.bankace.iam.application.permission;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import java.util.List;
import java.util.Map;

/** GET /me 的视图：权限列出全部模块。 */
public record CurrentUserView(String userId, String username, String name, List<String> roles,
                              Map<Module, PermissionLevel> permissions) {}
