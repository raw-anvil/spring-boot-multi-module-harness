package com.rawanvil.harness.ticket.batch;

import com.rawanvil.harness.ticket.application.command.TicketEnqueueCommand;
import com.rawanvil.harness.ticket.application.command.TicketEnqueueUseCase;
import com.rawanvil.harness.ticket.application.command.TicketSelection;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketEnqueueBatch {
    private final TicketEnqueueUseCase enqueue;

    public TicketEnqueueBatch(TicketEnqueueUseCase enqueue) {
        this.enqueue = enqueue;
    }

    @EventListener
    public void enqueue(TicketSelection selection) {
        enqueue.execute(new TicketEnqueueCommand(selection.ids()));
    }
}
