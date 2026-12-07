package com.bankace.treasury.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 出站端口：Treasury 运行参数（每次调用读取当前值，配置刷新后即生效）。 */
public interface TreasuryParameters {
    /** 当前业务日。 */
    LocalDate businessDate();

    /** 本行基础货币（如 USD）。 */
    String baseCurrency();

    /** 购汇合同触发阈值（USD 等值，严格大于才触发）。 */
    BigDecimal contractThresholdUsd();

    /** 本行 BIC（MT300 的 :82A: 与报头）。 */
    String ownBic();
}
