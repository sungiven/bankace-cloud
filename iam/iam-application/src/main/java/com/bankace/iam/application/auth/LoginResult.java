package com.bankace.iam.application.auth;

/** 登录/刷新结果。 */
public record LoginResult(String accessToken, String refreshToken, String tokenType, long expiresIn) {}
