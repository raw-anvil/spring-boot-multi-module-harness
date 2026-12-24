package com.rawanvil.harness.ticket.infra;

import com.rawanvil.harness.ticket.application.command.TicketLease;
import java.time.LocalDateTime;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

enum TicketClaims {
    JOB("ticket_job", "completed_at"),
    OUTBOX("ticket_outbox", "sent_at");

    private static final int MAX_ATTEMPTS = 3;
    private final String table;
    private final String pending;

    TicketClaims(String table, String completion) {
        this.table = table;
        this.pending = completion + " IS NULL AND failed_at IS NULL";
    }

    TicketLease claim(JdbcTemplate db) {
        expireExhausted(db);
        var candidates = db.query(selection(), (row, index) -> new TicketLease(row.getLong(1), row.getString(2),
                UUID.randomUUID().toString(), row.getObject(3, LocalDateTime.class), row.getInt(4) + 1),
                MAX_ATTEMPTS);
        var lease = candidates.stream().findFirst().orElseThrow(NoSuchElementException::new);
        reserve(db, lease);
        return lease;
    }

    private void expireExhausted(JdbcTemplate db) {
        db.update("UPDATE " + table + " SET failed_at = UTC_TIMESTAMP(6), lease_token = NULL, lease_until = NULL "
                + "WHERE attempts = ? AND lease_until <= UTC_TIMESTAMP(6) AND " + pending, MAX_ATTEMPTS);
    }

    private String selection() {
        return "SELECT job_id, ticket, UTC_TIMESTAMP(6), attempts FROM " + table + " WHERE " + pending + """
                 AND attempts < ? AND (retry_at IS NULL OR retry_at <= UTC_TIMESTAMP(6))
                 AND (lease_until IS NULL OR lease_until <= UTC_TIMESTAMP(6))
                 ORDER BY job_id LIMIT 1 FOR UPDATE SKIP LOCKED
                """;
    }

    private void reserve(JdbcTemplate db, TicketLease lease) {
        db.update("UPDATE " + table + " SET attempts = attempts + 1, claimed_at = ?, lease_token = ?, "
                + "lease_until = UTC_TIMESTAMP(6) + INTERVAL 60 SECOND, retry_at = NULL WHERE job_id = ?",
                lease.claimedAt(), lease.token(), lease.sequence());
    }

    String owned() {
        return " WHERE job_id = ? AND claimed_at = ? AND lease_token = ? AND lease_until > UTC_TIMESTAMP(6) AND "
                + pending;
    }

    boolean fail(JdbcTemplate db, TicketLease lease) {
        var sql = "UPDATE " + table + """
                 SET lease_token = NULL, lease_until = NULL,
                 failed_at = IF(attempts >= ?, UTC_TIMESTAMP(6), NULL),
                 retry_at = IF(attempts < ?, UTC_TIMESTAMP(6) + INTERVAL 30 SECOND, NULL)
                """ + owned();
        return db.update(sql, MAX_ATTEMPTS, MAX_ATTEMPTS, lease.sequence(), lease.claimedAt(), lease.token()) == 1;
    }
}
