package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.port.DealAuditRepository;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealAudit;
import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.quote.QuoteTerms;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 成交与审计轨迹的 JPA 实现。新成交用 {@code persist} 插入；{@link #save} 改写持久化上下文中（已加锁）的实体，
 * 提交时脏检查落库（与原先直接改托管实体一致，{@code @Version} 兜底），必须在事务内调用。
 */
@Repository
class DealRepositoryAdapter implements DealRepository, DealAuditRepository {
    private static final Sort LIST_ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("dealNo"));

    private final DealJpaRepository deals;
    private final DealAuditJpaRepository audits;
    private final EntityManager em;

    DealRepositoryAdapter(DealJpaRepository deals, DealAuditJpaRepository audits, EntityManager em) {
        this.deals = deals;
        this.audits = audits;
        this.em = em;
    }

    @Override
    public void insert(Deal d) {
        DealEntity e = new DealEntity(d.dealNo());
        e.setProduct(d.product());
        e.setSide(d.side());
        e.setPair(d.pair());
        e.setBaseCcy(d.baseCcy());
        e.setTermCcy(d.termCcy());
        e.setNotional(d.notional());
        e.setMid(d.mid());
        e.setBid(d.bid());
        e.setOffer(d.offer());
        e.setSpreadMethod(d.spreadMethod());
        e.setSpreadValue(d.spreadValue());
        e.setEffectiveSpread(d.effectiveSpread());
        e.setClientRate(d.clientRate());
        e.setCounterAmount(d.counterAmount());
        e.setSpreadIncome(d.spreadIncome());
        e.setDeviationPct(d.deviationPct());
        e.setUsdEquivalent(d.usdEquivalent());
        e.setCounterpartyCode(d.counterpartyCode());
        e.setTradeDate(d.tradeDate());
        e.setValueDate(d.valueDate());
        e.setBook(d.book());
        e.setContractNo(d.contractNo());
        e.setDeviationReason(d.deviationReason());
        e.setScreeningResult(d.screeningResult());
        e.setStatus(d.status());
        e.setMakerId(d.makerId());
        e.setMakerName(d.makerName());
        e.setCheckerId(d.checkerId());
        e.setCheckerName(d.checkerName());
        e.setApprovedAt(d.approvedAt());
        e.setRejectReason(d.rejectReason());
        e.setCreatedAt(d.createdAt());
        em.persist(e);
    }

    @Override
    public Optional<Deal> findById(String dealNo) {
        return deals.findById(dealNo).map(DealRepositoryAdapter::toDomain);
    }

    @Override
    public Optional<Deal> findForUpdate(String dealNo) {
        return deals.findForUpdate(dealNo).map(DealRepositoryAdapter::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Deal d) {
        DealEntity e = deals.findById(d.dealNo())
                .orElseThrow(() -> new IllegalStateException("成交不存在: " + d.dealNo()));
        e.setStatus(d.status());
        e.setCheckerId(d.checkerId());
        e.setCheckerName(d.checkerName());
        e.setApprovedAt(d.approvedAt());
        e.setRejectReason(d.rejectReason());
    }

    @Override
    public List<Deal> search(DealStatus status, PageQuery page) {
        PageRequest p = PageRequest.of(page.page(), page.size(), LIST_ORDER);
        List<DealEntity> rows = status == null ? deals.findPage(p) : deals.findByStatus(status, p);
        return rows.stream().map(DealRepositoryAdapter::toDomain).toList();
    }

    @Override
    public void append(DealAudit a) {
        audits.save(new DealAuditEntity(a.dealNo(), a.at(), a.userId(), a.userName(), a.role(), a.action(),
                a.comment()));
    }

    @Override
    public List<DealAudit> findByDealNo(String dealNo) {
        return audits.findByDealNoOrderByIdAsc(dealNo).stream()
                .map(a -> new DealAudit(a.getDealNo(), a.getAt(), a.getUserId(), a.getUserName(), a.getRole(),
                        a.getAction(), a.getComment()))
                .toList();
    }

    static Deal toDomain(DealEntity e) {
        QuoteTerms terms = new QuoteTerms(e.getPair(), e.getSide(), e.getNotional(), e.getSpreadMethod(),
                e.getSpreadValue(), e.getCounterpartyCode(), e.getValueDate(), e.getContractNo());
        PricingResult pricing = new PricingResult(e.getMid(), e.getBid(), e.getOffer(), e.getEffectiveSpread(),
                e.getClientRate(), e.getCounterAmount(), e.getSpreadIncome(), e.getDeviationPct(),
                e.getUsdEquivalent());
        return Deal.restore(e.getDealNo(), e.getProduct(), terms, pricing, e.getBaseCcy(), e.getTermCcy(),
                e.getTradeDate(), e.getBook(), e.getDeviationReason(), e.getScreeningResult(), e.getStatus(),
                e.getMakerId(), e.getMakerName(), e.getCheckerId(), e.getCheckerName(), e.getApprovedAt(),
                e.getRejectReason(), e.getCreatedAt());
    }
}
