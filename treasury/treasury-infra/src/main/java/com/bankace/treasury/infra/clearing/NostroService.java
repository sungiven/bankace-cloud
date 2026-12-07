package com.bankace.treasury.infra.clearing;

import com.bankace.treasury.application.port.NostroAccountRepository;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.refdata.NostroAccount;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Nostro 变动（spec §5.6.1a）：BUY base −N、term +A；SELL base +N、term −A。 */
@Service
public class NostroService {
    private final NostroAccountRepository nostros;

    public NostroService(NostroAccountRepository nostros) {
        this.nostros = nostros;
    }

    /** 按币种升序加 PESSIMISTIC_WRITE 锁；Nostro 账户缺失属配置错误。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<NostroAccount> lock(DealEntity d) {
        return Stream.of(d.getBaseCcy(), d.getTermCcy()).distinct().sorted().map(this::locked).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(DealEntity d) {
        lock(d);
        boolean buy = d.getSide() == Side.BUY;
        add(d.getBaseCcy(), buy ? d.getNotional().negate() : d.getNotional());
        add(d.getTermCcy(), buy ? d.getCounterAmount() : d.getCounterAmount().negate());
    }

    private void add(String ccy, BigDecimal delta) {
        NostroAccount n = locked(ccy);
        nostros.save(n.withBalance(n.balance().add(delta)));
    }

    private NostroAccount locked(String ccy) {
        return nostros.findForUpdate(ccy).orElseThrow(() -> new IllegalStateException("Nostro 账户未配置: " + ccy));
    }
}
