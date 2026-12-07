package com.bankace.treasury.domain.limits;

import java.util.List;

/** 限额线定位键：层级 + 引用键。 */
public record LimitKey(LimitLevel level, String refKey) {

    /** 即期占用层：集团 / 对手 / 产品（期限层仅远期 &gt; 1Y 占用，即期不占）。 */
    public static List<LimitKey> spotKeys(String counterpartyCode) {
        return List.of(new LimitKey(LimitLevel.GROUP, "FX_ALL"),
                new LimitKey(LimitLevel.COUNTERPARTY, counterpartyCode),
                new LimitKey(LimitLevel.PRODUCT, "SPOT"));
    }
}
