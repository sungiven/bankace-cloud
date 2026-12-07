package com.bankace.treasury.infra.accounting;

import com.bankace.treasury.infra.TreasuryProperties;
import com.bankace.treasury.infra.pricing.Side;
import com.bankace.treasury.infra.refdata.GlAccount;
import com.bankace.treasury.infra.refdata.GlAccountRepository;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/**
 * 即期外汇复式分录（spec §5.6.4）。科目：1801 头寸、2101 客户结算、6011 点差收入（term 币种）。
 * N = 名义（base），A = 对价（term），S = 点差收入（term）；side 为对手方向（§5.6.1a）。
 * <pre>
 * BUY ：D 1801-base N / C 2101-base N / D 2101-term A / C 1801-term A−S / C 6011-term S
 * SELL：D 2101-base N / C 1801-base N / D 1801-term A+S / C 2101-term A / C 6011-term S
 * </pre>
 */
@Service
public class AccountingService {
    static final String POSITION = "1801";
    static final String CLIENT = "2101";
    static final String INCOME = "6011";

    private final JournalEntryRepository journal;
    private final GlAccountRepository gl;
    private final TreasuryProperties props;

    public AccountingService(JournalEntryRepository journal, GlAccountRepository gl, TreasuryProperties props) {
        this.journal = journal;
        this.gl = gl;
        this.props = props;
    }

    /** 生成并写入分录；写入前断言每币种借=贷。须在调用方事务内。 */
    public List<JournalEntryEntity> postFxSpot(DealEntity d) {
        String base = d.getBaseCcy();
        String term = d.getTermCcy();
        BigDecimal n = d.getNotional();
        BigDecimal a = d.getCounterAmount();
        BigDecimal s = d.getSpreadIncome();
        String memo = d.getContractNo() == null ? d.getDealNo() : d.getDealNo() + " · " + d.getContractNo();

        List<JournalEntryEntity> lines = new ArrayList<>();
        if (d.getSide() == Side.BUY) {
            add(lines, d, memo, "D", POSITION, base, n);
            add(lines, d, memo, "C", CLIENT, base, n);
            add(lines, d, memo, "D", CLIENT, term, a);
            add(lines, d, memo, "C", POSITION, term, a.subtract(s));
            add(lines, d, memo, "C", INCOME, term, s);
        } else {
            add(lines, d, memo, "D", CLIENT, base, n);
            add(lines, d, memo, "C", POSITION, base, n);
            add(lines, d, memo, "D", POSITION, term, a.add(s));
            add(lines, d, memo, "C", CLIENT, term, a);
            add(lines, d, memo, "C", INCOME, term, s);
        }
        assertBalanced(lines);
        return journal.saveAll(lines);
    }

    /** 每币种借方合计 = 贷方合计，否则抛 IllegalStateException。 */
    static void assertBalanced(List<JournalEntryEntity> lines) {
        Map<String, BigDecimal> net = new TreeMap<>();
        for (JournalEntryEntity e : lines) {
            BigDecimal signed = "D".equals(e.getDc()) ? e.getAmount() : e.getAmount().negate();
            net.merge(e.getCurrency(), signed, BigDecimal::add);
        }
        net.forEach((ccy, v) -> {
            if (v.signum() != 0) {
                throw new IllegalStateException("分录借贷不平衡: " + ccy + " 借贷差额 " + v.toPlainString());
            }
        });
    }

    private void add(List<JournalEntryEntity> lines, DealEntity d, String memo, String dc, String code, String ccy,
            BigDecimal amount) {
        if (amount.signum() < 0) {
            throw new IllegalStateException("分录金额不得为负: " + code + "-" + ccy + " " + amount.toPlainString());
        }
        if (amount.signum() == 0) {
            return; // 零金额行（如零点差的收入行）不入账；journal_entry.amount 有 CHECK (amount > 0)
        }
        String name = gl.findById(new GlAccount.Key(code, ccy)).map(GlAccount::getName)
                .orElseThrow(() -> new IllegalStateException("会计科目未配置: " + code + "-" + ccy));
        lines.add(new JournalEntryEntity(d.getDealNo(), lines.size() + 1, props.getBusinessDate(), code, name, ccy, dc,
                amount, memo));
    }
}
