package com.rawanvil.harness.ticket.worker;

import com.rawanvil.harness.ticket.application.command.TicketQueue;
import com.rawanvil.harness.ticket.application.command.TicketDraftCreateUseCase;
import com.rawanvil.harness.ticket.application.command.TicketDraftRun;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketDraftCreateWorker {
    private final TicketQueue tickets;
    private final TicketDraftCreateUseCase drafts;

    public TicketDraftCreateWorker(TicketQueue tickets, TicketDraftCreateUseCase drafts) {
        this.tickets = tickets;
        this.drafts = drafts;
    }

    @EventListener(TicketDraftRun.class)
    public void processOne() {
        drafts.execute(tickets.take());
    }
}
