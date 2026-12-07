package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.limits.LimitLine;
import java.util.List;
import java.util.Optional;

/** 出站端口：限额线（行级悲观锁，按 id 升序加锁）。 */
public interface LimitRepository {
    /** 不加锁读取。 */
    Optional<LimitLine> findByKey(LimitKey key);

    /** 只取 id（不装载整行），供按 id 升序加锁前排序用。 */
    Optional<Long> findIdByKey(LimitKey key);

    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<LimitLine> findByIdForUpdate(Long id);

    /** 写回已用额度（须在调用方事务内、且该行已加锁）。 */
    void save(LimitLine line);

    /** 全部限额线，按 id 升序。 */
    List<LimitLine> findAllOrderById();
}
