package com.bankace.treasury.application.refdata;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.port.CounterpartyRepository;
import com.bankace.treasury.application.port.CurrencyPairRepository;
import com.bankace.treasury.application.port.CurrencyRepository;
import com.bankace.treasury.application.port.NostroAccountRepository;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.refdata.Counterparty;
import com.bankace.treasury.domain.refdata.Currency;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import com.bankace.treasury.domain.refdata.NostroAccount;
import java.util.List;
import org.springframework.stereotype.Service;

/** 参考数据查询；未知引用一律 TRE-4001 UNKNOWN_REFERENCE。 */
@Service
public class ReferenceDataService {
    private final CurrencyPairRepository pairs;
    private final CurrencyRepository currencies;
    private final CounterpartyRepository counterparties;
    private final NostroAccountRepository nostros;

    public ReferenceDataService(CurrencyPairRepository pairs, CurrencyRepository currencies,
            CounterpartyRepository counterparties, NostroAccountRepository nostros) {
        this.pairs = pairs;
        this.currencies = currencies;
        this.counterparties = counterparties;
        this.nostros = nostros;
    }

    public CurrencyPair currencyPair(String pair) {
        return pairs.findByPair(pair).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知币种对: " + pair));
    }

    public Currency currency(String code) {
        return currencies.findByCode(code).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知币种: " + code));
    }

    public Counterparty counterparty(String code) {
        return counterparties.findByCode(code).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知对手: " + code));
    }

    /** 全部 Nostro 账户，按币种升序（只读视图，不加锁）。 */
    public List<NostroAccount> nostroAccounts() {
        return nostros.findAllOrderByCurrency();
    }
}
