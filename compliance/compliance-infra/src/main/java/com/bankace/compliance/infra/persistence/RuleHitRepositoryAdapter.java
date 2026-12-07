package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.port.RuleHitRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
class RuleHitRepositoryAdapter implements RuleHitRepository {
    private final RuleHitJpaRepository jpa;
    private final ObjectMapper json;

    RuleHitRepositoryAdapter(RuleHitJpaRepository jpa, ObjectMapper json) {
        this.jpa = jpa;
        this.json = json;
    }

    @Override
    public void insertIgnore(long txnId, String ruleCode, Map<String, Object> details) {
        jpa.insertIgnore(txnId, ruleCode, toJson(details));
    }

    @Override
    public List<Hit> findByTxnIds(Collection<Long> txnIds) {
        return jpa.findByTxnIdIn(txnIds).stream().map(h -> new Hit(h.getTxnId(), h.getRuleCode())).toList();
    }

    private String toJson(Map<String, Object> details) {
        try {
            return json.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize rule hit details", e);
        }
    }
}
