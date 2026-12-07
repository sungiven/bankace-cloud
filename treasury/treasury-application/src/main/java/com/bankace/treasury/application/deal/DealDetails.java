package com.bankace.treasury.application.deal;

import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealAudit;
import java.util.List;

/** 成交 + 审计轨迹（详情视图用）。 */
public record DealDetails(Deal deal, List<DealAudit> audit) {}
