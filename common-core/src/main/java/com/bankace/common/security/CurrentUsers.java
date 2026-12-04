package com.bankace.common.security;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public final class CurrentUsers {
    private CurrentUsers() {}

    /** 从 SecurityContext 取当前用户；未认证抛 COM-4010。 */
    public static CurrentUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken t) {
            return CurrentUser.fromJwt(t.getToken());
        }
        throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "未登录或令牌无效");
    }
}
