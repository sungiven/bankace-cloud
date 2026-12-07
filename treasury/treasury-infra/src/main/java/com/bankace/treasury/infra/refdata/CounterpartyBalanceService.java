package com.bankace.treasury.infra.refdata;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.infra.pricing.Side;
import com.bankace.treasury.infra.trading.CheckCode;
import com.bankace.treasury.infra.trading.CheckLevel;
import com.bankace.treasury.infra.trading.CheckResult;
import com.bankace.treasury.infra.trading.DealEntity;
import com.bankace.treasury.infra.trading.TreasuryErrorCode;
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

    /** 按币种升序加 PESSIMISTIC_WRITE 锁（收款币种缺行先补 0 行；支付币种缺行不补，apply 时按不足处理）。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(DealEntity d) {
        String cp = d.getCounterpartyCode();
        balances.ensureExists(cp, receiveCcy(d));
        Stream.of(d.getBaseCcy(), d.getTermCcy()).distinct().sorted().forEach(ccy -> balances.findForUpdate(cp, ccy));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(DealEntity d) {
        lock(d);
        String cp = d.getCounterpartyCode();
        boolean buy = d.getSide() == Side.BUY;
        String payCcy = buy ? d.getTermCcy() : d.getBaseCcy();
        BigDecimal pay = buy ? d.getCounterAmount() : d.getNotional();
        BigDecimal receive = buy ? d.getNotional() : d.getCounterAmount();

        CounterpartyBalance payRow = balances.findForUpdate(cp, payCcy).orElse(null);
        BigDecimal have = payRow == null ? BigDecimal.ZERO : payRow.getBalance();
        if (payRow == null || have.compareTo(pay) < 0) {
            Map<String, Object> det = new LinkedHashMap<>();
            det.put("currency", payCcy);
            det.put("required", pay);
            det.put("balance", have);
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过",
                    List.of(new CheckResult(CheckCode.INSUFFICIENT_BALANCE, CheckLevel.BLOCK,
                            "对手 " + payCcy + " 结算余额不足", det)));
        }
        payRow.setBalance(have.subtract(pay));
        CounterpartyBalance recvRow = balances.findForUpdate(cp, receiveCcy(d)).orElseThrow();
        recvRow.setBalance(recvRow.getBalance().add(receive));
    }

    private static String receiveCcy(DealEntity d) {
        return d.getSide() == Side.BUY ? d.getBaseCcy() : d.getTermCcy();
    }
}
