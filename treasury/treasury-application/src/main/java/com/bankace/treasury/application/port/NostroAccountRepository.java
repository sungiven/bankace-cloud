package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.NostroAccount;
import java.util.List;
import java.util.Optional;

/** 出站端口：Nostro 账户（行级悲观锁）。 */
public interface NostroAccountRepository {
    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<NostroAccount> findForUpdate(String currency);

    /** 全部账户，按币种升序。 */
    List<NostroAccount> findAllOrderByCurrency();

    /** 写回已存在账户的余额（须在调用方事务内、且该行已加锁）。 */
    void save(NostroAccount account);
}
