package com.bankace.iam.application.port;

import java.util.Optional;

/** 出站端口：refresh token 存储。 */
public interface RefreshTokenStore {
    /** 签发新的 refresh token 并登记归属用户。 */
    String issue(String userId);

    /** 原子消费：旧令牌只能被成功消费一次，返回 userId；空白/不存在/已用返回 empty。 */
    Optional<String> consume(String token);

    /** 仅当令牌属于该用户时才删除（空白令牌忽略），防止删除他人令牌。 */
    void revokeIfOwnedBy(String token, String userId);
}
