package com.bankace.treasury.domain.deal;

/** 成交编号规则：{@code FX-<业务日年份>-<序列值>}（序列不补零）。 */
public final class DealNo {
    private DealNo() {}

    public static String of(int businessYear, long sequence) {
        return "FX-" + businessYear + "-" + sequence;
    }
}
