package com.bankace.iam.domain.auth;

import java.time.Duration;
import java.util.Optional;

/**
 * 登录失败锁定策略（纯函数）。计数在校验密码之前预占（每次尝试 +1，成功登录清零）：
 * <ul>
 *   <li>计数 ≤ {@code maxAttempts} 允许继续校验密码，超过即锁定；</li>
 *   <li>首次计数开启 {@code window} 窗口；</li>
 *   <li>计数到达 {@code maxAttempts}（触发锁定的那次失败）时把过期时间重置为完整的 {@code lockDuration}，
 *       保证锁定期总是从锁定时刻起算；锁定期间的后续尝试不再延长。</li>
 * </ul>
 * 计数存储须原子地执行“自增 + 按 {@link #expiryAfter} 设过期”。
 */
public record LoginLockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {
    public static final LoginLockoutPolicy DEFAULT =
            new LoginLockoutPolicy(5, Duration.ofMinutes(15), Duration.ofMinutes(15));

    /** 预占后的计数为 {@code attempt} 时，是否允许继续校验密码。 */
    public boolean permits(long attempt) {
        return attempt <= maxAttempts;
    }

    /** 计数自增到 {@code attempt} 后应设置的过期时间；empty 表示保持现有过期时间。 */
    public Optional<Duration> expiryAfter(long attempt) {
        if (attempt == 1) {
            return Optional.of(window);
        }
        if (attempt == maxAttempts) {
            return Optional.of(lockDuration);
        }
        return Optional.empty();
    }
}
