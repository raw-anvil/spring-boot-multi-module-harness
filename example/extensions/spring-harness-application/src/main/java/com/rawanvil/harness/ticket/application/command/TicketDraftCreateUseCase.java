package com.rawanvil.harness.ticket.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class TicketDraftCreateUseCase {
    private final TicketQueue tickets;
    private final TicketCustomerClient customers;
    private final TicketDraftClient generator;
    private final TicketReviewNotifier mailbox;

    public TicketDraftCreateUseCase(TicketQueue tickets, TicketCustomerClient customers,
            TicketDraftClient generator, TicketReviewNotifier mailbox) {
        this.tickets = tickets;
        this.customers = customers;
        this.generator = generator;
        this.mailbox = mailbox;
    }

    public void execute() {
        var ticket = tickets.take();
        var topic = customers.topic(ticket);
        var draft = generator.draft(topic);
        mailbox.submit(ticket, draft);
    }
}
