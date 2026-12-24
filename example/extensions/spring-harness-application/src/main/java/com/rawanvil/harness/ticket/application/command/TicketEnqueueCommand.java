package com.rawanvil.harness.ticket.application.command;

import java.util.List;

public record TicketEnqueueCommand(List<String> ids) {
    public TicketEnqueueCommand {
        ids = List.copyOf(ids);
    }
}
