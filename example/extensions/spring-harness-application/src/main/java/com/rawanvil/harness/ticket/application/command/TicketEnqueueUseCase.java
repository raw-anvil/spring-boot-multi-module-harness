package com.rawanvil.harness.ticket.application.command;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("extension-demo")
public class TicketEnqueueUseCase {
    private final TicketQueue tickets;

    public TicketEnqueueUseCase(TicketQueue tickets) {
        this.tickets = tickets;
    }

    public void execute(TicketEnqueueCommand command) {
        command.ids().forEach(tickets::publish);
    }
}
