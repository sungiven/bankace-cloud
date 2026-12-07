package com.bankace.treasury.application.port;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealStatus;
import java.util.List;
import java.util.Optional;

/** 出站端口：成交。 */
public interface DealRepository {
    /** 新增成交（须在调用方事务内）。 */
    void insert(Deal deal);

    Optional<Deal> findById(String dealNo);

    /** 加 PESSIMISTIC_WRITE 行锁读取。 */
    Optional<Deal> findForUpdate(String dealNo);

    /** 写回已存在成交的复核结果（状态、复核人、批准时刻、驳回理由）；须在调用方事务内、且该行已加锁。 */
    void save(Deal deal);

    /** 按创建时间倒序、成交号倒序分页；status 为空不过滤。 */
    List<Deal> search(DealStatus status, PageQuery page);
}
