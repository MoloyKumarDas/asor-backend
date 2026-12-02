package com.asor.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;


@Component
@Order(1)
@RequiredArgsConstructor
public class LegacyRoleMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyRoleMigration.class);

    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        try {
            int changed = jdbc.update("update users set role = 'CUSTOMER' where role = 'ORGANIZER'");
            if (changed > 0) {
                log.warn("{} old ORGANIZER account(s) were converted to normal users. "
                        + "Only admins can organise events now.", changed);
            }
        } catch (DataAccessException e) {
            log.debug("Legacy role migration skipped: {}", e.getMessage());
        }
    }
}
