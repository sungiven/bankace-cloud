package com.bankace.iam.application.port;

/**
 * 出站端口：登录失败计数存储。实现须按 {@link com.bankace.iam.domain.auth.LoginLockoutPolicy}
 * 原子地“自增 + 设过期”，以免“先检查后计数”被并发绕过。
 */
public interface LoginAttemptCounter {
    /** 在校验密码之前预占一次尝试，返回预占后的计数。 */
    long acquire(String username);

    /** 登录成功：清零。 */
    void reset(String username);
}
