package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.clearing.Position;
import java.util.List;
import java.util.Optional;

/** 出站端口：我行币种头寸（行级悲观锁）。 */
public interface PositionRepository {
    /** 并发安全的"缺行则插入 0"。 */
    void ensureExists(String currency);

    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<Position> findForUpdate(String currency);

    /** 写回已存在头寸的金额（须在调用方事务内、且该行已加锁）。 */
    void save(Position position);

    /** 全部头寸，按币种升序。 */
    List<Position> findAllOrderByCurrency();
}
