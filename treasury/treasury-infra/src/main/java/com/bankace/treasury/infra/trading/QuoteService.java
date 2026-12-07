package com.bankace.treasury.infra.trading;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.infra.pricing.PricingEngine;
import com.bankace.treasury.infra.pricing.PricingRequest;
import com.bankace.treasury.infra.pricing.PricingResult;
import com.bankace.treasury.infra.refdata.CurrencyPair;
import com.bankace.treasury.infra.refdata.CurrencyPairRepository;
import com.bankace.treasury.infra.refdata.CurrencyRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class QuoteService {
    public static final Duration TTL = Duration.ofSeconds(30);

    private final CurrencyPairRepository pairs;
    private final CurrencyRepository currencies;
    private final PricingEngine engine;
    private final PreTradeChecker checker;
    private final QuoteStore store;

    public QuoteService(CurrencyPairRepository pairs, CurrencyRepository currencies, PricingEngine engine,
            PreTradeChecker checker, QuoteStore store) {
        this.pairs = pairs;
        this.currencies = currencies;
        this.engine = engine;
        this.checker = checker;
        this.store = store;
    }

    /** 取价：存在 BLOCK 时返回检查结果但不落报价（quoteId=null）。 */
    public QuoteResponse quote(QuoteRequest r) {
        CurrencyPair cp = pairs.findById(r.pair()).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知币种对: " + r.pair()));
        var baseUsdPer = currencies.findById(cp.getBaseCcy()).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知币种: " + cp.getBaseCcy())).getUsdPer();
        PricingResult p = engine.price(new PricingRequest(cp.getBaseCcy(), cp.getTermCcy(), cp.getMid(), cp.getPip(),
                cp.getOneSidePips(), r.side(), r.notional(), r.spreadMethod(), r.spreadValue(), baseUsdPer));
        List<CheckResult> checks = checker.check(r, p);
        // 合同规则未触发时，报价不携带合同号（防止后续回填/占用无关或他人合同）；空白视为未提供
        boolean contractUsed = checks.stream().anyMatch(
                c -> c.code() == CheckCode.CONTRACT_REQUIRED || c.code() == CheckCode.CONTRACT_BACKFILL);
        QuoteRequest q = new QuoteRequest(r.pair(), r.side(), r.notional(), r.spreadMethod(), r.spreadValue(),
                r.counterpartyCode(), r.valueDate(),
                contractUsed && r.contractNo() != null && !r.contractNo().isBlank() ? r.contractNo().trim() : null);
        boolean blocked = checks.stream().anyMatch(c -> c.level() == CheckLevel.BLOCK);
        Instant expires = Instant.now().plus(TTL);
        String id = null;
        if (!blocked) {
            id = UUID.randomUUID().toString();
            store.save(new Quote(id, q, p, checks, expires), TTL);
        }
        return new QuoteResponse(id, r.pair(), r.side(), r.notional(), p.mid(), p.bid(), p.offer(),
                p.effectiveSpread(), p.clientRate(), p.counterAmount(), p.spreadIncome(), p.deviationPct(),
                p.usdEquivalent(), checks, expires);
    }
}
