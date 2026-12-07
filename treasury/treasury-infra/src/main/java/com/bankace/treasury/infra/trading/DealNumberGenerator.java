package com.bankace.treasury.infra.trading;

import com.bankace.treasury.infra.TreasuryProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DealNumberGenerator {
    private final JdbcTemplate jdbc;
    private final TreasuryProperties props;

    public DealNumberGenerator(JdbcTemplate jdbc, TreasuryProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    public String next() {
        Long n = jdbc.queryForObject("select nextval('treasury.deal_no_seq')", Long.class);
        return "FX-" + props.getBusinessDate().getYear() + "-" + n;
    }
}
