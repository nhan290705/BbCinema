package com.example.bbcinema.config;

import com.example.bbcinema.enums.PaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Hibernate writes a CHECK constraint listing the values of each {@code @Enumerated(STRING)} column when it creates a
 * table, but {@code ddl-auto=update} never widens it. When an enum gains a value (orders can now be REFUNDED), the
 * constraint of an existing database is rebuilt here from the enum, so the new value can be stored.
 */
@Configuration
public class EnumConstraintPatch {
    private static final Logger LOG = LoggerFactory.getLogger(EnumConstraintPatch.class);

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public ApplicationRunner widenEnumConstraints(JdbcTemplate jdbc) {
        return args -> widen(jdbc, "orders", "payment_status", "orders_payment_status_check", PaymentStatus.class);
    }

    static void widen(JdbcTemplate jdbc, String table, String column, String constraint, Class<? extends Enum<?>> type) {
        String database = jdbc.execute((java.sql.Connection connection) -> connection.getMetaData().getDatabaseProductName());
        if (!"PostgreSQL".equals(database)) return;
        // Resolved through the search path, like the unqualified names Hibernate uses.
        String definition = jdbc.query("""
                select pg_get_constraintdef(c.oid) from pg_constraint c
                where c.conrelid = to_regclass(?) and c.conname = ?
                """, rs -> rs.next() ? rs.getString(1) : null, table, constraint);
        if (definition == null) return;
        var values = Arrays.stream(type.getEnumConstants()).map(Enum::name).toList();
        if (values.stream().allMatch(value -> definition.contains("'" + value + "'"))) return;
        String allowed = values.stream().map(value -> "'" + value + "'").collect(Collectors.joining(", "));
        jdbc.execute("alter table " + table + " drop constraint " + constraint);
        jdbc.execute("alter table " + table + " add constraint " + constraint + " check (" + column + " in (" + allowed + "))");
        LOG.info("Widened {}.{} to allow {}", table, column, values);
    }
}
