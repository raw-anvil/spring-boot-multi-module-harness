package com.rawanvil.harness.ticket.batch;

import com.rawanvil.harness.ticket.application.command.TicketQueue;
import com.rawanvil.harness.ticket.application.command.TicketEnqueueCommand;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketEnqueueBatch {
    private final TicketQueue tickets;

    public TicketEnqueueBatch(TicketQueue tickets) {
        this.tickets = tickets;
    }

    @EventListener
    public void enqueue(TicketEnqueueCommand batch) {
        if (batch.ids().size() > 100) {
            throw new IllegalArgumentException("Limit each batch to 100 tickets");
        }
        batch.ids().forEach(tickets::publish);
    }
}
