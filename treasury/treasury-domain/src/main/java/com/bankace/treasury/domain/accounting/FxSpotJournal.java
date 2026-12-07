package com.bankace.treasury.domain.accounting;

import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 即期外汇复式分录（spec §5.6.4）。科目：1801 头寸、2101 客户结算、6011 点差收入（term 币种）。
 * N = 名义（base），A = 对价（term），S = 点差收入（term）；side 为对手方向（§5.6.1a）。
 * <pre>
 * BUY ：D 1801-base N / C 2101-base N / D 2101-term A / C 1801-term A−S / C 6011-term S
 * SELL：D 2101-base N / C 1801-base N / D 1801-term A+S / C 2101-term A / C 6011-term S
 * </pre>
 */
public final class FxSpotJournal {
    public static final String POSITION = "1801";
    public static final String CLIENT = "2101";
    public static final String INCOME = "6011";

    private FxSpotJournal() {}

    /** 生成分录并断言每币种借=贷；零金额行不入账，负金额或科目未配置 → IllegalStateException。 */
    public static List<JournalEntry> build(Deal d, LocalDate entryDate, AccountNames names) {
        String base = d.baseCcy();
        String term = d.termCcy();
        BigDecimal n = d.notional();
        BigDecimal a = d.counterAmount();
        BigDecimal s = d.spreadIncome();
        String memo = d.memo();

        List<JournalEntry> lines = new ArrayList<>();
        if (d.side() == Side.BUY) {
            add(lines, d, entryDate, names, memo, "D", POSITION, base, n);
            add(lines, d, entryDate, names, memo, "C", CLIENT, base, n);
            add(lines, d, entryDate, names, memo, "D", CLIENT, term, a);
            add(lines, d, entryDate, names, memo, "C", POSITION, term, a.subtract(s));
            add(lines, d, entryDate, names, memo, "C", INCOME, term, s);
        } else {
            add(lines, d, entryDate, names, memo, "D", CLIENT, base, n);
            add(lines, d, entryDate, names, memo, "C", POSITION, base, n);
            add(lines, d, entryDate, names, memo, "D", POSITION, term, a.add(s));
            add(lines, d, entryDate, names, memo, "C", CLIENT, term, a);
            add(lines, d, entryDate, names, memo, "C", INCOME, term, s);
        }
        assertBalanced(lines);
        return List.copyOf(lines);
    }

    /** 每币种借方合计 = 贷方合计，否则抛 IllegalStateException。 */
    public static void assertBalanced(List<JournalEntry> lines) {
        Map<String, BigDecimal> net = new TreeMap<>();
        for (JournalEntry e : lines) {
            BigDecimal signed = "D".equals(e.dc()) ? e.amount() : e.amount().negate();
            net.merge(e.currency(), signed, BigDecimal::add);
        }
        net.forEach((ccy, v) -> {
            if (v.signum() != 0) {
                throw new IllegalStateException("分录借贷不平衡: " + ccy + " 借贷差额 " + v.toPlainString());
            }
        });
    }

    private static void add(List<JournalEntry> lines, Deal d, LocalDate entryDate, AccountNames names, String memo,
            String dc, String code, String ccy, BigDecimal amount) {
        if (amount.signum() < 0) {
            throw new IllegalStateException("分录金额不得为负: " + code + "-" + ccy + " " + amount.toPlainString());
        }
        if (amount.signum() == 0) {
            return; // 零金额行（如零点差的收入行）不入账；journal_entry.amount 有 CHECK (amount > 0)
        }
        String name = names.nameOf(code, ccy)
                .orElseThrow(() -> new IllegalStateException("会计科目未配置: " + code + "-" + ccy));
        lines.add(new JournalEntry(d.dealNo(), lines.size() + 1, entryDate, code, name, ccy, dc, amount, memo));
    }
}
