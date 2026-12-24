package com.rawanvil.harness.ticket.application.command;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;

class TicketTestQueue implements TicketQueue {
    final ArrayDeque<String> waiting = new ArrayDeque<>();
    final HashMap<String, String> completed = new HashMap<>();

    public void publish(List<String> ids) {
        waiting.addAll(ids);
    }

    public boolean fail(TicketLease lease) {
        return true;
    }

    public TicketLease claim() {
        return new TicketLease(1, waiting.remove(), "test", java.time.LocalDateTime.MIN, 1);
    }

    public void complete(TicketLease lease, String draft) {
        completed.put(lease.ticket(), draft);
    }
}
