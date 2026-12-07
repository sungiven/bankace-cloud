package com.bankace.iam.application.port;

/** 出站端口：密码校验。 */
public interface PasswordVerifier {
    boolean matches(String rawPassword, String passwordHash);

    /** 用户不存在/无密码时做一次同等耗时的比对，避免通过响应时间枚举用户。 */
    void matchDummy(String rawPassword);
}
