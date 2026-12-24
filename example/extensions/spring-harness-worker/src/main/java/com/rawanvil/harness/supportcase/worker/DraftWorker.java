package com.rawanvil.harness.supportcase.worker;

import com.rawanvil.harness.supportcase.application.command.TicketQueue;
import com.rawanvil.harness.supportcase.application.command.CreateDraftUseCase;
import com.rawanvil.harness.supportcase.application.command.ProcessNext;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class DraftWorker {
    private final TicketQueue tickets;
    private final CreateDraftUseCase drafts;

    public DraftWorker(TicketQueue tickets, CreateDraftUseCase drafts) {
        this.tickets = tickets;
        this.drafts = drafts;
    }

    @EventListener(ProcessNext.class)
    public void processOne() {
        drafts.execute(tickets.take());
    }
}
