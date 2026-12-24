package com.rawanvil.harness.ticket.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class TicketDraftCreateUseCase {
    private final TicketQueue tickets;
    private final TicketCustomerClient customers;
    private final TicketDraftClient generator;

    public TicketDraftCreateUseCase(TicketQueue tickets, TicketCustomerClient customers,
            TicketDraftClient generator) {
        this.tickets = tickets;
        this.customers = customers;
        this.generator = generator;
    }

    public void execute() {
        var lease = tickets.claim();
        lease.guard("ticket.draft.create", () -> {
            var topic = customers.topic(lease.ticket());
            var draft = generator.draft(topic);
            tickets.complete(lease, draft);
        }, tickets::fail);
    }
}
