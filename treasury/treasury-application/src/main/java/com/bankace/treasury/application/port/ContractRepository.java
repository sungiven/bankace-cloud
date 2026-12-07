package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.contracts.PurposeContract;
import java.util.List;
import java.util.Optional;

/** 出站端口：用途合同台账（行级悲观锁）。 */
public interface ContractRepository {
    /** 不加锁读取。 */
    Optional<PurposeContract> findByNo(String contractNo);

    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<PurposeContract> findForUpdate(String contractNo);

    /** 写回已用额度（须在调用方事务内、且该行已加锁）。 */
    void save(PurposeContract contract);

    /** 全部合同，按合同号升序。 */
    List<PurposeContract> findAllOrderByNo();
}
