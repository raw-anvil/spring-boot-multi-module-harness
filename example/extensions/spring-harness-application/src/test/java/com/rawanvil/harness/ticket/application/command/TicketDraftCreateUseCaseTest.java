package com.rawanvil.harness.ticket.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class TicketDraftCreateUseCaseTest {
    @Test
    void externalCallsStayOutsideTransactions() throws NoSuchMethodException {
        var type = TicketDraftCreateUseCase.class;
        var attributes = new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource();
        assertNull(attributes.getTransactionAttribute(type.getMethod("execute"), type),
                "Keep draft creation outside transactions");
    }

    @Test
    void routesDraftToReview() {
        var tickets = new TicketTestQueue();
        var useCase = new TicketDraftCreateUseCase(tickets, id -> "refund", topic -> "Review " + topic);
        tickets.publish(List.of("T1", "T2"));
        useCase.execute();
        assertEquals("T2", tickets.claim().ticket());
        assertEquals("Review refund", tickets.completed.get("T1"));
    }
}
