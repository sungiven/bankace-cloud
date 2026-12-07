package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.deal.DealAudit;
import java.util.List;

/** 出站端口：成交审计轨迹。 */
public interface DealAuditRepository {
    void append(DealAudit audit);

    /** 某成交的审计轨迹，按写入顺序。 */
    List<DealAudit> findByDealNo(String dealNo);
}
