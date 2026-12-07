package com.bankace.treasury.application.clearing;

import com.bankace.treasury.application.port.NostroAccountRepository;
import com.bankace.treasury.domain.clearing.CashMovement;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.refdata.NostroAccount;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Nostro 变动（spec §5.6.1a）：BUY base −N、term +A；SELL base +N、term −A（见 {@link CashMovement}）。 */
@Service
public class NostroService {
    private final NostroAccountRepository nostros;

    public NostroService(NostroAccountRepository nostros) {
        this.nostros = nostros;
    }

    /** 按币种升序加 PESSIMISTIC_WRITE 锁；Nostro 账户缺失属配置错误。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<NostroAccount> lock(Deal d) {
        return CashMovement.lockOrder(d).stream().map(this::locked).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(Deal d) {
        lock(d);
        for (CashMovement m : CashMovement.of(d)) {
            NostroAccount n = locked(m.currency());
            nostros.save(n.withBalance(n.balance().add(m.delta())));
        }
    }

    private NostroAccount locked(String ccy) {
        return nostros.findForUpdate(ccy).orElseThrow(() -> new IllegalStateException("Nostro 账户未配置: " + ccy));
    }
}
