package com.rawanvil.harness.ticket.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class TicketReviewSendUseCase {
    private final TicketOutboxQueue outbox;
    private final TicketReviewNotifier mailbox;

    public TicketReviewSendUseCase(TicketOutboxQueue outbox, TicketReviewNotifier mailbox) {
        this.outbox = outbox;
        this.mailbox = mailbox;
    }

    public void execute() {
        var delivery = outbox.claim();
        delivery.lease().guard("ticket.review.send", () -> deliver(delivery), outbox::fail);
    }

    private void deliver(TicketDelivery delivery) {
        mailbox.submit(delivery.lease().ticket(), delivery.draft());
        outbox.acknowledge(delivery.lease());
    }
}
