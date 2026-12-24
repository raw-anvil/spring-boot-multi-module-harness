package com.rawanvil.harness.ticket.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import org.junit.jupiter.api.Test;

class TicketDraftCreateUseCaseTest implements TicketQueue {
    private final java.util.ArrayDeque<String> tickets = new java.util.ArrayDeque<>();

    public void publish(String ticket) {
        tickets.add(ticket);
    }

    public String take() {
        return tickets.remove();
    }

    @Test
    void routesDraftToReview() {
        var inbox = new HashMap<String, String>();
        var useCase = new TicketDraftCreateUseCase(this, id -> "refund", topic -> "Review " + topic, inbox::put);
        publish("T1");
        publish("T2");
        useCase.execute();
        assertEquals("T2", take());
        assertEquals("Review refund", inbox.get("T1"));
    }
}
