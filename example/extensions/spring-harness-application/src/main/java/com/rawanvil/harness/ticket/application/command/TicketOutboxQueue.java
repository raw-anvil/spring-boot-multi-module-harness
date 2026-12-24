package com.rawanvil.harness.ticket.application.command;

public interface TicketOutboxQueue {
    TicketDelivery claim();

    void acknowledge(TicketLease lease);

    boolean fail(TicketLease lease);
}
