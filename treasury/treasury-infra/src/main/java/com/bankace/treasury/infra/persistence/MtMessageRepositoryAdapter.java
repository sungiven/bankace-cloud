package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.port.MtMessageRepository;
import com.bankace.treasury.domain.clearing.MtMessage;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

/** SWIFT 报文的 JPA 实现（{@link MtMessageEntity} 为 Persistable，新建即 persist，不先 select）。 */
@Repository
class MtMessageRepositoryAdapter implements MtMessageRepository {
    private static final Sort LIST_ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("ref"));

    private final MtMessageJpaRepository jpa;

    MtMessageRepositoryAdapter(MtMessageJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void insert(MtMessage m) {
        jpa.save(new MtMessageEntity(m.ref(), m.dealNo(), m.msgType(), m.status(), m.body(), m.createdAt()));
    }

    @Override
    public List<MtMessage> search(String dealNo, PageQuery page) {
        Pageable p = PageRequest.of(page.page(), page.size(), LIST_ORDER);
        var rows = dealNo == null ? jpa.findAll(p).getContent() : jpa.findByDealNo(dealNo, p);
        return rows.stream().map(e -> new MtMessage(e.getRef(), e.getDealNo(), e.getMsgType(), e.getStatus(),
                e.getBody(), e.getCreatedAt())).toList();
    }
}
