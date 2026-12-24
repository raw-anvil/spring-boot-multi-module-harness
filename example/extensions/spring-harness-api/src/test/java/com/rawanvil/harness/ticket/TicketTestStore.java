package com.rawanvil.harness.ticket;

import com.rawanvil.harness.ticket.application.command.TicketDelivery;
import com.rawanvil.harness.ticket.application.command.TicketLease;
import com.rawanvil.harness.ticket.application.command.TicketOutboxQueue;
import com.rawanvil.harness.ticket.application.command.TicketQueue;
import java.util.ArrayDeque;
import java.util.List;

class TicketTestStore implements TicketQueue {
    private final ArrayDeque<String> jobs = new ArrayDeque<>();
    private final ArrayDeque<TicketDelivery> events = new ArrayDeque<>();

    public void publish(List<String> ids) {
        jobs.addAll(ids);
    }

    public boolean fail(TicketLease lease) {
        return true;
    }

    public TicketLease claim() {
        return new TicketLease(1, jobs.remove(), "test", java.time.LocalDateTime.MIN, 1);
    }

    public void complete(TicketLease lease, String draft) {
        events.add(new TicketDelivery(lease, draft));
    }

    TicketOutboxQueue outbox() {
        return new TicketOutboxQueue() {
            public boolean fail(TicketLease lease) {
                return true;
            }

            public TicketDelivery claim() {
                return events.element();
            }

            public void acknowledge(TicketLease lease) {
                events.remove();
            }
        };
    }
}
