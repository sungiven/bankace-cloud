package com.bankace.treasury.application.quote;

import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.port.QuoteStore;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.PricingEngine;
import com.bankace.treasury.domain.pricing.PricingRequest;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.quote.Quote;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** 取价用例：定价 → 成交前检查 → 无 BLOCK 时落报价（TTL 30s，单次有效）。 */
@Service
public class QuoteService {
    private final ReferenceDataService refdata;
    private final PricingEngine engine;
    private final PreTradeChecker checker;
    private final QuoteStore store;

    public QuoteService(ReferenceDataService refdata, PricingEngine engine, PreTradeChecker checker,
            QuoteStore store) {
        this.refdata = refdata;
        this.engine = engine;
        this.checker = checker;
        this.store = store;
    }

    /** 取价：存在 BLOCK 时返回检查结果但不落报价（quoteId=null）。 */
    public QuoteResult quote(QuoteTerms r) {
        CurrencyPair cp = refdata.currencyPair(r.pair());
        BigDecimal baseUsdPer = refdata.currency(cp.baseCcy()).usdPer();
        PricingResult p = engine.price(new PricingRequest(cp.baseCcy(), cp.termCcy(), cp.mid(), cp.pip(),
                cp.oneSidePips(), r.side(), r.notional(), r.spreadMethod(), r.spreadValue(), baseUsdPer));
        List<CheckResult> checks = checker.check(r, p);
        // 合同规则未触发时，报价不携带合同号（防止后续回填/占用无关或他人合同）；空白视为未提供
        boolean contractUsed = checks.stream().anyMatch(
                c -> c.code() == CheckCode.CONTRACT_REQUIRED || c.code() == CheckCode.CONTRACT_BACKFILL);
        QuoteTerms q = r.withContractNo(
                contractUsed && r.contractNo() != null && !r.contractNo().isBlank() ? r.contractNo().trim() : null);
        boolean blocked = checks.stream().anyMatch(c -> c.level() == CheckLevel.BLOCK);
        Instant expires = Instant.now().plus(Quote.TTL);
        String id = null;
        if (!blocked) {
            id = UUID.randomUUID().toString();
            store.save(new Quote(id, q, p, checks, expires), Quote.TTL);
        }
        return new QuoteResult(id, r, p, checks, expires);
    }
}
