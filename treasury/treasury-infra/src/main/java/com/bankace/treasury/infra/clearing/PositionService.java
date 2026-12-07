package com.bankace.treasury.infra.clearing;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 头寸变动（spec §5.6.1a）：BUY base −N、term +A；SELL base +N、term −A。 */
@Service
public class PositionService {
    private final PositionRepository positions;

    public PositionService(PositionRepository positions) {
        this.positions = positions;
    }

    /** 缺行先插 0，再按币种升序加 PESSIMISTIC_WRITE 锁。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<PositionEntity> lock(DealEntity d) {
        return Stream.of(d.getBaseCcy(), d.getTermCcy()).distinct().sorted().map(ccy -> {
            positions.ensureExists(ccy);
            return positions.findForUpdate(ccy).orElseThrow();
        }).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(DealEntity d) {
        lock(d);
        boolean buy = d.getSide() == Side.BUY;
        add(d.getBaseCcy(), buy ? d.getNotional().negate() : d.getNotional());
        add(d.getTermCcy(), buy ? d.getCounterAmount() : d.getCounterAmount().negate());
    }

    private void add(String ccy, BigDecimal delta) {
        PositionEntity p = positions.findForUpdate(ccy).orElseThrow();
        p.setAmount(p.getAmount().add(delta));
    }
}
