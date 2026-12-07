package com.bankace.treasury.application.refdata;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.port.CounterpartyBalanceRepository;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.refdata.CounterpartyBalance;
import com.bankace.treasury.domain.refdata.FxSettlement;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对手结算余额变动：BUY 对手付 term −A、收 base +N；SELL 付 base −N、收 term +A。
 * 支付币种余额不足 → TRE-4221 INSUFFICIENT_BALANCE；收款币种缺行时插入 0 余额行。
 */
@Service
public class CounterpartyBalanceService {
    private final CounterpartyBalanceRepository balances;

    public CounterpartyBalanceService(CounterpartyBalanceRepository balances) {
        this.balances = balances;
    }

    /** 不加锁读取余额；缺行视为 0。 */
    public BigDecimal balanceOf(String counterpartyCode, String currency) {
        return balances.find(counterpartyCode, currency).map(CounterpartyBalance::balance).orElse(BigDecimal.ZERO);
    }

    /** 按币种升序加 PESSIMISTIC_WRITE 锁（收款币种缺行先补 0 行；支付币种缺行不补，apply 时按不足处理）。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(FxSettlement s) {
        String cp = s.counterpartyCode();
        balances.ensureExists(cp, s.receiveCcy());
        Stream.of(s.baseCcy(), s.termCcy()).distinct().sorted().forEach(ccy -> balances.findForUpdate(cp, ccy));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(FxSettlement s) {
        lock(s);
        String cp = s.counterpartyCode();
        String payCcy = s.payCcy();
        BigDecimal pay = s.payAmount();

        CounterpartyBalance payRow = balances.findForUpdate(cp, payCcy).orElse(null);
        BigDecimal have = payRow == null ? BigDecimal.ZERO : payRow.balance();
        if (payRow == null || have.compareTo(pay) < 0) {
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("currency", payCcy);
            det.put("required", pay);
            det.put("balance", have);
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过",
                    List.of(new CheckResult(CheckCode.INSUFFICIENT_BALANCE, CheckLevel.BLOCK,
                            "对手 " + payCcy + " 结算余额不足", det)));
        }
        balances.save(payRow.withBalance(have.subtract(pay)));
        CounterpartyBalance recvRow = balances.findForUpdate(cp, s.receiveCcy()).orElseThrow();
        balances.save(recvRow.withBalance(recvRow.balance().add(s.receiveAmount())));
    }
}
