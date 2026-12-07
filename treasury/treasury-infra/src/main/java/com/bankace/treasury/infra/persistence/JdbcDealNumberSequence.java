package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.DealNumberSequence;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 成交编号序列：PostgreSQL 序列 {@code treasury.deal_no_seq}。 */
@Component
class JdbcDealNumberSequence implements DealNumberSequence {
    private final JdbcTemplate jdbc;

    JdbcDealNumberSequence(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long next() {
        Long n = jdbc.queryForObject("select nextval('treasury.deal_no_seq')", Long.class);
        return n;
    }
}
