package com.rawanvil.harness.ticket.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class TicketDraftCreateUseCase {
    private final TicketCustomerClient customers;
    private final TicketDraftClient generator;
    private final TicketReviewNotifier mailbox;

    public TicketDraftCreateUseCase(TicketCustomerClient customers, TicketDraftClient generator, TicketReviewNotifier mailbox) {
        this.customers = customers;
        this.generator = generator;
        this.mailbox = mailbox;
    }

    public void execute(String ticket) {
        var topic = customers.topic(ticket);
        var draft = generator.draft(topic);
        mailbox.submit(ticket, draft);
    }
}
