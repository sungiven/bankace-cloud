package com.bankace.compliance.domain.rule;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.time.LocalDate;
import java.util.List;

/** 规则评估上下文：数据只能经此获取（规则本身不访问仓库）。 */
public interface RuleContext {
    TxnFacts current();

    /** 当前主体在 [from, to]（含端点）内的全部流水，含当前笔。 */
    List<TxnFacts> subjectTxnsBetween(LocalDate from, LocalDate to);
}
