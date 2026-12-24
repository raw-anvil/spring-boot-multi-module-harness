package com.rawanvil.harness.ticket.application.command;

import java.util.List;

public record TicketEnqueueCommand(List<String> ids) {
    public TicketEnqueueCommand {
        if (ids.size() > 100) {
            throw new IllegalArgumentException("Limit each batch to 100 tickets");
        }
        ids = List.copyOf(ids);
    }
}
