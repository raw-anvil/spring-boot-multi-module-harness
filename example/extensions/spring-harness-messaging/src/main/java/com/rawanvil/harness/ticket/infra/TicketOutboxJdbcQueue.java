package com.rawanvil.harness.ticket.infra;

import com.rawanvil.harness.ticket.application.command.TicketLease;
import com.rawanvil.harness.ticket.application.command.TicketOutboxQueue;
import com.rawanvil.harness.ticket.application.command.TicketDelivery;
import java.util.NoSuchElementException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("extension-demo")
public class TicketOutboxJdbcQueue implements TicketOutboxQueue {
    private final JdbcTemplate jdbc;

    public TicketOutboxJdbcQueue(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = NoSuchElementException.class)
    public TicketDelivery claim() {
        var lease = TicketClaims.OUTBOX.claim(jdbc);
        var sql = "SELECT draft FROM ticket_outbox WHERE job_id = ?";
        return new TicketDelivery(lease, jdbc.queryForObject(sql, String.class, lease.sequence()));
    }

    @Transactional
    public void acknowledge(TicketLease lease) {
        var sql = "UPDATE ticket_outbox SET sent_at = UTC_TIMESTAMP(6), "
                + "lease_token = NULL, lease_until = NULL" + TicketClaims.OUTBOX.owned();
        if (jdbc.update(sql, lease.sequence(), lease.claimedAt(), lease.token()) != 1) {
            throw new IllegalStateException("Expired outbox lease");
        }
    }

    @Transactional
    public boolean fail(TicketLease lease) {
        return TicketClaims.OUTBOX.fail(jdbc, lease);
    }
}
