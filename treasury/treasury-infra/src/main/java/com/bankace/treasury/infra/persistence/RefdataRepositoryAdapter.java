package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.CurrencyPairRepository;
import com.bankace.treasury.application.port.CurrencyRepository;
import com.bankace.treasury.application.port.GlAccountRepository;
import com.bankace.treasury.application.port.HolidayRepository;
import com.bankace.treasury.domain.refdata.Currency;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import com.bankace.treasury.domain.refdata.GlAccount;
import com.bankace.treasury.domain.refdata.Holiday;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 只读参考数据（币种、货币对、总账科目、节假日）的 JPA 实现。 */
@Repository
class RefdataRepositoryAdapter
        implements CurrencyRepository, CurrencyPairRepository, GlAccountRepository, HolidayRepository {
    private final CurrencyJpaRepository currencies;
    private final CurrencyPairJpaRepository pairs;
    private final GlAccountJpaRepository gl;
    private final HolidayJpaRepository holidays;

    RefdataRepositoryAdapter(CurrencyJpaRepository currencies, CurrencyPairJpaRepository pairs,
            GlAccountJpaRepository gl, HolidayJpaRepository holidays) {
        this.currencies = currencies;
        this.pairs = pairs;
        this.gl = gl;
        this.holidays = holidays;
    }

    @Override
    public Optional<Currency> findByCode(String code) {
        return currencies.findById(code).map(c -> new Currency(c.getCode(), c.getDecimals(), c.getUsdPer()));
    }

    @Override
    public Optional<CurrencyPair> findByPair(String pair) {
        return pairs.findById(pair).map(p -> new CurrencyPair(p.getPair(), p.getBaseCcy(), p.getTermCcy(), p.getMid(),
                p.getPip(), p.getOneSidePips()));
    }

    @Override
    public Optional<GlAccount> find(String code, String currency) {
        return gl.findById(new GlAccountEntity.Key(code, currency))
                .map(a -> new GlAccount(a.getCode(), a.getCurrency(), a.getName(), a.getNormalSide()));
    }

    @Override
    public List<Holiday> findByCurrencyIn(Collection<String> currencies) {
        return holidays.findByCurrencyIn(currencies).stream()
                .map(h -> new Holiday(h.getHolidayDate(), h.getCurrency(), h.getName())).toList();
    }
}
