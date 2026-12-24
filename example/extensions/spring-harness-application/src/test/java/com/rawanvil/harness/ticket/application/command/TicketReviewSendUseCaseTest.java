package com.rawanvil.harness.ticket.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;

class TicketReviewSendUseCaseTest implements TicketOutboxQueue {
    private final TicketLease pending = new TicketLease(1, "T1", "token", java.time.LocalDateTime.MIN, 1);
    private TicketLease acknowledged;
    private TicketLease failed;

    public boolean fail(TicketLease lease) {
        failed = lease;
        return true;
    }

    public TicketDelivery claim() {
        return new TicketDelivery(pending, "draft");
    }

    public void acknowledge(TicketLease lease) {
        acknowledged = lease;
    }

    @Test
    void acknowledgesOnlyAfterDelivery() {
        var inbox = new HashMap<String, String>();
        new TicketReviewSendUseCase(this, inbox::put).execute();
        assertEquals("draft", inbox.get("T1"));
        assertEquals(pending, acknowledged);
    }

    @Test
    void failedDeliveryStaysPending() {
        var send = new TicketReviewSendUseCase(this, (ticket, draft) -> {
            throw new IllegalStateException("offline");
        });
        assertThrows(IllegalStateException.class, send::execute);
        assertNull(acknowledged);
        assertEquals(pending, failed);
    }

    @Test
    void sendOutsideTransaction() throws NoSuchMethodException {
        var type = TicketReviewSendUseCase.class;
        var source = new AnnotationTransactionAttributeSource();
        assertNull(source.getTransactionAttribute(type.getMethod("execute"), type));
    }
}
