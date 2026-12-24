package com.rawanvil.harness.ticket.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayDeque;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class TicketEnqueueUseCaseTest implements TicketQueue {
    private final ArrayDeque<String> queue = new ArrayDeque<>();

    public void publish(String ticket) {
        queue.add(ticket);
    }

    public String take() {
        return queue.remove();
    }

    @Test
    void publishesOneHundred() {
        var enqueue = new TicketEnqueueUseCase(this);
        enqueue.execute(new TicketEnqueueCommand(Collections.nCopies(100, "T1")));
        assertEquals(100, queue.size());
    }

    @Test
    void rejectsBeforePublishing() {
        var enqueue = new TicketEnqueueUseCase(this);
        var ids = Collections.nCopies(101, "T1");
        assertThrows(IllegalArgumentException.class, () -> enqueue.execute(new TicketEnqueueCommand(ids)));
        assertEquals(0, queue.size());
    }
}
