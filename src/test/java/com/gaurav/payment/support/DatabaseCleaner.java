package com.gaurav.payment.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseCleaner {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseCleaner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void clean() {
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 0");
        try {
            jdbcTemplate.execute("TRUNCATE TABLE ledger_entries");
            jdbcTemplate.execute("TRUNCATE TABLE ledger_transactions");
            jdbcTemplate.execute("TRUNCATE TABLE consumed_payment_events");
            jdbcTemplate.execute("TRUNCATE TABLE outbox_events");
            jdbcTemplate.execute("TRUNCATE TABLE payment_attempts");
            jdbcTemplate.execute("TRUNCATE TABLE payments");
            jdbcTemplate.execute("TRUNCATE TABLE accounts");
            jdbcTemplate.execute("TRUNCATE TABLE customers");
        } finally {
            jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
    }
}
