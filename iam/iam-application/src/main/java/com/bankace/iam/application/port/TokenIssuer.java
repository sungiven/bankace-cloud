package com.bankace.iam.application.port;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.iam.domain.user.User;
import java.util.Map;

/** 出站端口：access token 签发（claims：sub、username、name、roles、perms）。 */
public interface TokenIssuer {
    IssuedToken issue(User user, Map<Module, PermissionLevel> permissions);
}
