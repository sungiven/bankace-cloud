package com.bankace.iam.application.port;

/** 出站端口：登录日志。 */
public interface LoginLogRepository {
    void record(LoginLogEntry entry);
}
