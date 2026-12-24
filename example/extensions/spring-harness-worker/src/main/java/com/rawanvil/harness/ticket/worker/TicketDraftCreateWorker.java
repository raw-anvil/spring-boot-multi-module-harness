package com.rawanvil.harness.ticket.worker;

import com.rawanvil.harness.ticket.application.command.TicketDraftCreateUseCase;
import com.rawanvil.harness.ticket.application.command.TicketDraftRun;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketDraftCreateWorker {
    private final TicketDraftCreateUseCase drafts;

    public TicketDraftCreateWorker(TicketDraftCreateUseCase drafts) {
        this.drafts = drafts;
    }

    @EventListener
    public void process(TicketDraftRun run) {
        for (int index = 0; index < run.count(); index++) {
            drafts.execute();
        }
    }
}
