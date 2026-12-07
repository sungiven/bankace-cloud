package com.bankace.iam.application.port;

/** 一条登录日志（成功或失败）。 */
public record LoginLogEntry(String username, String ip, String userAgent, boolean success, String failureReason) {}
