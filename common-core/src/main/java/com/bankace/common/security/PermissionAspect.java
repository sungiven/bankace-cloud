package com.bankace.common.security;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;

@Aspect
public class PermissionAspect {

    @Before("@annotation(rp)")
    public void check(JoinPoint jp, RequirePermission rp) {
        CurrentUser user = CurrentUsers.current();
        if (!user.levelOf(rp.module()).atLeast(rp.level())) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN,
                    "权限不足：需要 " + rp.module() + " 的 " + rp.level() + " 权限");
        }
    }
}
