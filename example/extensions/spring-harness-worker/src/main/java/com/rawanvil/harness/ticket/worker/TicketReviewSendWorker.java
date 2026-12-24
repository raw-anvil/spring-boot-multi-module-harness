package com.rawanvil.harness.ticket.worker;

import com.rawanvil.harness.ticket.application.command.TicketReviewRun;
import com.rawanvil.harness.ticket.application.command.TicketReviewSendUseCase;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketReviewSendWorker {
    private final TicketReviewSendUseCase send;

    public TicketReviewSendWorker(TicketReviewSendUseCase send) {
        this.send = send;
    }

    @EventListener
    public void process(TicketReviewRun run) {
        for (int index = 0; index < run.count(); index++) {
            send.execute();
        }
    }
}
