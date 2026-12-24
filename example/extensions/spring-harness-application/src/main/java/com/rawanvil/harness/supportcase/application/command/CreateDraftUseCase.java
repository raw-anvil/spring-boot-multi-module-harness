package com.rawanvil.harness.supportcase.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class CreateDraftUseCase {
    private final CustomerLookup customers;
    private final ReplyGenerator generator;
    private final ReviewMailbox mailbox;

    public CreateDraftUseCase(CustomerLookup customers, ReplyGenerator generator, ReviewMailbox mailbox) {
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
