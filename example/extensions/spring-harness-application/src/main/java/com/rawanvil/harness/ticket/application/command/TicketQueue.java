package com.rawanvil.harness.ticket.application.command;

import java.util.List;

public interface TicketQueue {
    void publish(List<String> ids);

    TicketLease claim();

    void complete(TicketLease lease, String draft);

    boolean fail(TicketLease lease);
}
