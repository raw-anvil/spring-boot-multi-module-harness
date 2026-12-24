package com.rawanvil.harness.supportcase.batch;

import com.rawanvil.harness.supportcase.application.command.TicketQueue;
import com.rawanvil.harness.supportcase.application.command.QueueTickets;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketBatch {
    private final TicketQueue tickets;

    public TicketBatch(TicketQueue tickets) {
        this.tickets = tickets;
    }

    @EventListener
    public void enqueue(QueueTickets batch) {
        if (batch.ids().size() > 100) {
            throw new IllegalArgumentException("Limit each batch to 100 tickets");
        }
        batch.ids().forEach(tickets::publish);
    }
}
