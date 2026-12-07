package com.bankace.treasury.application;

import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.treasury.application.accounting.AccountingService;
import com.bankace.treasury.application.booking.DealBookingService;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.clearing.NostroService;
import com.bankace.treasury.application.clearing.PositionService;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.deal.DealService;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.port.*;
import com.bankace.treasury.application.refdata.BusinessCalendarService;
import com.bankace.treasury.application.refdata.CounterpartyBalanceService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.accounting.JournalEntry;
import com.bankace.treasury.domain.clearing.MtMessage;
import com.bankace.treasury.domain.clearing.Position;
import com.bankace.treasury.domain.contracts.ContractDealLink;
import com.bankace.treasury.domain.contracts.PurposeContract;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealAudit;
import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.limits.LimitLevel;
import com.bankace.treasury.domain.limits.LimitLine;
import com.bankace.treasury.domain.limits.LimitUsage;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.Quote;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.Counterparty;
import com.bankace.treasury.domain.refdata.CounterpartyBalance;
import com.bankace.treasury.domain.refdata.Currency;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import com.bankace.treasury.domain.refdata.GlAccount;
import com.bankace.treasury.domain.refdata.NostroAccount;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * 应用层单测夹具：全部出站端口的内存实现 + 真实应用服务装配。所有"写"操作按发生顺序记入 {@link #log}
 * （如 {@code limit:consume:FX_ALL}、{@code journal:5}、{@code position:EUR}、{@code mt300:MT300-…}、
 * {@code deal:ACTIVE}、{@code audit:APPROVE}、{@code event:booked}），用于断言用例的行为与顺序。
 * 种子：EUR/USD，非居民对手 JPM_LDN（不触发合同），业务日 2026-11-11（周三），即期起息 2026-11-13。
 */
public class InMemoryTreasury {
    public static final LocalDate BUSINESS_DATE = LocalDate.of(2026, 11, 11);
    public static final LocalDate SPOT = LocalDate.of(2026, 11, 13);
    public static final String CP = "JPM_LDN";

    public final List<String> log = new ArrayList<>();
    public final Map<String, Deal> deals = new TreeMap<>();
    public final List<DealAudit> audits = new ArrayList<>();
    public final List<JournalEntry> journal = new ArrayList<>();
    public final List<MtMessage> mtMessages = new ArrayList<>();
    public final Map<String, Position> positions = new TreeMap<>();
    public final Map<String, NostroAccount> nostros = new TreeMap<>();
    public final Map<String, CounterpartyBalance> balances = new TreeMap<>();
    public final Map<Long, LimitLine> limits = new TreeMap<>();
    public final Map<String, Quote> quotes = new TreeMap<>();
    public final List<Object[]> bookedEvents = new ArrayList<>();
    private long seq = 41;

    // ---- 端口 -----------------------------------------------------------------------------------

    final DealRepository dealRepo = new DealRepository() {
        public void insert(Deal d) { deals.put(d.dealNo(), d); log.add("deal:insert:" + d.status()); }
        public Optional<Deal> findById(String no) { return Optional.ofNullable(deals.get(no)); }
        public Optional<Deal> findForUpdate(String no) { return findById(no); }
        public void save(Deal d) { deals.put(d.dealNo(), d); log.add("deal:" + d.status()); }
        public List<Deal> search(DealStatus s, PageQuery p) { return List.copyOf(deals.values()); }
    };
    final DealAuditRepository auditRepo = new DealAuditRepository() {
        public void append(DealAudit a) { audits.add(a); log.add("audit:" + a.action()); }
        public List<DealAudit> findByDealNo(String no) {
            return audits.stream().filter(a -> a.dealNo().equals(no)).toList();
        }
    };
    final DealEventPort events = new DealEventPort() {
        public void submitted(Deal d) { log.add("event:submitted"); }
        public void rejected(Deal d) { log.add("event:rejected:" + d.status()); }
        public void booked(Deal d, int lines, String ref) {
            bookedEvents.add(new Object[] {d.dealNo(), d.status(), lines, ref});
            log.add("event:booked");
        }
    };
    final JournalEntryRepository journalRepo = new JournalEntryRepository() {
        public List<JournalEntry> saveAll(List<JournalEntry> lines) {
            journal.addAll(lines);
            log.add("journal:" + lines.size());
            return lines;
        }
        public List<JournalEntry> search(String d, String a, PageQuery p) { return List.copyOf(journal); }
        public List<AccountTotals> totalsByAccount() { return List.of(); }
        public List<AccountDealRow> dealsOf(String c, String ccy, PageQuery p) { return List.of(); }
    };
    final MtMessageRepository mtRepo = new MtMessageRepository() {
        public void insert(MtMessage m) { mtMessages.add(m); log.add("mt300:" + m.ref()); }
        public List<MtMessage> search(String d, PageQuery p) { return List.copyOf(mtMessages); }
    };
    final PositionRepository positionRepo = new PositionRepository() {
        public void ensureExists(String ccy) { positions.putIfAbsent(ccy, new Position(ccy, BigDecimal.ZERO)); }
        public Optional<Position> findForUpdate(String ccy) { return Optional.ofNullable(positions.get(ccy)); }
        public void save(Position p) { positions.put(p.currency(), p); log.add("position:" + p.currency()); }
        public List<Position> findAllOrderByCurrency() { return List.copyOf(positions.values()); }
    };
    final NostroAccountRepository nostroRepo = new NostroAccountRepository() {
        public Optional<NostroAccount> findForUpdate(String ccy) { return Optional.ofNullable(nostros.get(ccy)); }
        public List<NostroAccount> findAllOrderByCurrency() { return List.copyOf(nostros.values()); }
        public void save(NostroAccount n) { nostros.put(n.currency(), n); log.add("nostro:" + n.currency()); }
    };
    final CounterpartyBalanceRepository balanceRepo = new CounterpartyBalanceRepository() {
        public Optional<CounterpartyBalance> find(String cp, String ccy) {
            return Optional.ofNullable(balances.get(cp + "/" + ccy));
        }
        public Optional<CounterpartyBalance> findForUpdate(String cp, String ccy) { return find(cp, ccy); }
        public void ensureExists(String cp, String ccy) {
            balances.putIfAbsent(cp + "/" + ccy, new CounterpartyBalance(cp, ccy, BigDecimal.ZERO));
        }
        public void save(CounterpartyBalance b) {
            balances.put(b.counterpartyCode() + "/" + b.currency(), b);
            log.add("balance:" + b.currency());
        }
    };
    final LimitRepository limitRepo = new LimitRepository() {
        public Optional<LimitLine> findByKey(LimitKey k) {
            return limits.values().stream().filter(l -> l.key().equals(k)).findFirst();
        }
        public Optional<Long> findIdByKey(LimitKey k) { return findByKey(k).map(LimitLine::id); }
        public Optional<LimitLine> findByIdForUpdate(Long id) { return Optional.ofNullable(limits.get(id)); }
        public void save(LimitLine l) { limits.put(l.id(), l); }
        public List<LimitLine> findAllOrderById() { return List.copyOf(limits.values()); }
    };
    final LimitUsageRepository usageRepo = (LimitUsage u) ->
            log.add("limit:consume:" + limits.get(u.limitId()).refKey());
    final ContractRepository contractRepo = new ContractRepository() {
        public Optional<PurposeContract> findByNo(String no) { return Optional.empty(); }
        public Optional<PurposeContract> findForUpdate(String no) { return Optional.empty(); }
        public void save(PurposeContract c) { log.add("contract:" + c.contractNo()); }
        public List<PurposeContract> findAllOrderByNo() { return List.of(); }
    };
    final ContractDealLinkRepository linkRepo = new ContractDealLinkRepository() {
        public void insert(ContractDealLink l) { log.add("contract-link:" + l.contractNo()); }
        public List<ContractDealLink> findAllOrderByContractNoAndDealNo() { return List.of(); }
    };
    final QuoteStore quoteStore = new QuoteStore() {
        public void save(Quote q, Duration ttl) { quotes.put(q.quoteId(), q); }
        public Optional<Quote> peek(String id) { return Optional.ofNullable(quotes.get(id)); }
        public Optional<Quote> take(String id) { return Optional.ofNullable(quotes.remove(id)); }
    };
    final TreasuryParameters params = new TreasuryParameters() {
        public LocalDate businessDate() { return BUSINESS_DATE; }
        public String baseCurrency() { return "USD"; }
        public BigDecimal contractThresholdUsd() { return new BigDecimal("50000"); }
        public String ownBic() { return "BKACKZKA"; }
    };

    // ---- 装配真实应用服务 ---------------------------------------------------------------------------

    public final ReferenceDataService refdata = new ReferenceDataService(
            pair -> "EUR/USD".equals(pair) ? Optional.of(new CurrencyPair("EUR/USD", "EUR", "USD",
                    new BigDecimal("1.08520000"), new BigDecimal("0.0001"), 2)) : Optional.empty(),
            code -> Optional.of(new Currency(code, 2, BigDecimal.ONE)),
            code -> CP.equals(code) ? Optional.of(new Counterparty(CP, "JPMorgan London", "CHASGB2L", false))
                    : Optional.empty(),
            nostroRepo);
    public final LimitService limitService = new LimitService(limitRepo, usageRepo);
    public final ContractService contractService = new ContractService(contractRepo, linkRepo);
    public final CounterpartyBalanceService balanceService = new CounterpartyBalanceService(balanceRepo);
    public final PreTradeChecker checker = new PreTradeChecker(refdata, balanceService, limitService,
            contractService, new BusinessCalendarService(ccys -> List.of()), params);
    public final AccountingService accounting = new AccountingService(journalRepo,
            (code, ccy) -> Optional.of(new GlAccount(code, ccy, "acct-" + code, "D")), params);
    public final DealService dealService = new DealService(quoteStore, checker, dealRepo, auditRepo,
            () -> ++seq, events, refdata, params);
    public final DealBookingService booking = new DealBookingService(dealRepo, auditRepo, checker, limitService,
            accounting, new PositionService(positionRepo), balanceService, new NostroService(nostroRepo),
            new com.bankace.treasury.domain.clearing.Mt300Builder(), mtRepo, contractService, refdata, events,
            params);

    public InMemoryTreasury() {
        limits.put(1L, new LimitLine(1L, LimitLevel.GROUP, "FX_ALL", "集团", new BigDecimal("30000000"),
                new BigDecimal("9200000")));
        limits.put(2L, new LimitLine(2L, LimitLevel.COUNTERPARTY, CP, "JPM", new BigDecimal("8000000"),
                new BigDecimal("1000000")));
        limits.put(3L, new LimitLine(3L, LimitLevel.PRODUCT, "SPOT", "即期", new BigDecimal("12000000"),
                new BigDecimal("3200000")));
        balances.put(CP + "/USD", new CounterpartyBalance(CP, "USD", new BigDecimal("10000000")));
        balances.put(CP + "/EUR", new CounterpartyBalance(CP, "EUR", new BigDecimal("5000000")));
        nostros.put("EUR", new NostroAccount("EUR", "Deutsche", "EUR-001", new BigDecimal("20000000")));
        nostros.put("USD", new NostroAccount("USD", "Citi NY", "USD-001", new BigDecimal("50000000")));
    }

    // ---- 样本 ---------------------------------------------------------------------------------

    public static QuoteTerms terms() {
        return new QuoteTerms("EUR/USD", Side.BUY, new BigDecimal("1000000"), SpreadMethod.PIPS, new BigDecimal("2"),
                CP, SPOT, null);
    }

    public static PricingResult pricing() {
        return new PricingResult(new BigDecimal("1.08520000"), new BigDecimal("1.08500000"),
                new BigDecimal("1.08540000"), new BigDecimal("0.00020000"), new BigDecimal("1.08540000"),
                new BigDecimal("1085400.00"), new BigDecimal("200.00"), new BigDecimal("0.0184"),
                new BigDecimal("1085000.00"));
    }

    /** 放入一笔待复核成交（制单人 U-maker）。 */
    public Deal pendingDeal(String dealNo) {
        Deal d = Deal.restore(dealNo, Deal.PRODUCT_SPOT, terms(), pricing(), "EUR", "USD", BUSINESS_DATE, "FX-SPOT",
                null, Deal.SCREENING_NOT_PERFORMED, DealStatus.PENDING_REVIEW, "U-maker", "maker", null, null, null,
                null, Instant.parse("2026-11-11T02:00:00Z"));
        deals.put(dealNo, d);
        return d;
    }

    /** 放入一张有效报价。 */
    public Quote quote(String quoteId) {
        Quote q = new Quote(quoteId, terms(), pricing(), List.of(), Instant.now().plus(Quote.TTL));
        quotes.put(quoteId, q);
        return q;
    }

    public static CurrentUser user(String id, String name, String role) {
        return new CurrentUser(id, name, name, role == null ? List.of() : List.of(role),
                Map.of(Module.TREASURY, PermissionLevel.APPROVE));
    }

    public BigDecimal used(String refKey) {
        return limits.values().stream().filter(l -> l.refKey().equals(refKey)).findFirst().orElseThrow().usedAmount();
    }
}
