package com.bankace.treasury.application.clearing;

import com.bankace.treasury.application.port.PositionRepository;
import com.bankace.treasury.domain.clearing.CashMovement;
import com.bankace.treasury.domain.clearing.Position;
import com.bankace.treasury.domain.deal.Deal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 头寸变动（spec §5.6.1a）：BUY base −N、term +A；SELL base +N、term −A（见 {@link CashMovement}）。 */
@Service
public class PositionService {
    private final PositionRepository positions;

    public PositionService(PositionRepository positions) {
        this.positions = positions;
    }

    /** 缺行先插 0，再按币种升序加 PESSIMISTIC_WRITE 锁。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Position> lock(Deal d) {
        return CashMovement.lockOrder(d).stream().map(ccy -> {
            positions.ensureExists(ccy);
            return positions.findForUpdate(ccy).orElseThrow();
        }).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(Deal d) {
        lock(d);
        for (CashMovement m : CashMovement.of(d)) {
            Position p = positions.findForUpdate(m.currency()).orElseThrow();
            positions.save(p.plus(m.delta()));
        }
    }
}
