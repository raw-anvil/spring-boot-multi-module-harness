package com.rawanvil.harness.ticket.infra;

import com.rawanvil.harness.ticket.application.command.TicketLease;
import com.rawanvil.harness.ticket.application.command.TicketQueue;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("extension-demo")
public class TicketJdbcQueue implements TicketQueue {
    private final JdbcTemplate jdbc;

    public TicketJdbcQueue(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void publish(List<String> ids) {
        jdbc.batchUpdate("INSERT INTO ticket_job (ticket) VALUES (?)", ids, 100,
                (stmt, ticket) -> stmt.setString(1, ticket));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = NoSuchElementException.class)
    public TicketLease claim() {
        return TicketClaims.JOB.claim(jdbc);
    }

    @Transactional
    public void complete(TicketLease lease, String draft) {
        var sql = "UPDATE ticket_job SET draft = ?, completed_at = UTC_TIMESTAMP(6), "
                + "lease_token = NULL, lease_until = NULL" + TicketClaims.JOB.owned();
        if (jdbc.update(sql, draft, lease.sequence(), lease.claimedAt(), lease.token()) != 1) {
            throw new IllegalStateException("Expired job lease");
        }
        jdbc.update("INSERT INTO ticket_outbox (job_id, ticket, draft) SELECT job_id, ticket, draft "
                + "FROM ticket_job WHERE job_id = ?", lease.sequence());
    }

    @Transactional
    public boolean fail(TicketLease lease) {
        return TicketClaims.JOB.fail(jdbc, lease);
    }
}
