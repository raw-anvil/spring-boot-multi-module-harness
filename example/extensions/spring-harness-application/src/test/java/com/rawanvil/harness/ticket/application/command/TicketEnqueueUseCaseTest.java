package com.rawanvil.harness.ticket.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import org.junit.jupiter.api.Test;

class TicketEnqueueUseCaseTest {
    private final TicketTestQueue queue = new TicketTestQueue();

    @Test
    void publishesOneHundred() {
        var enqueue = new TicketEnqueueUseCase(queue);
        enqueue.execute(new TicketEnqueueCommand(Collections.nCopies(100, "T1")));
        assertEquals(100, queue.waiting.size());
    }

    @Test
    void rejectsEveryOversizedBatch() {
        for (int size = 101; size <= 1000; size++) {
            rejectsBeforePublishing(size);
        }
        var sizes = new java.util.Random(130);
        for (int sample = 0; sample < 64; sample++) {
            rejectsBeforePublishing(sizes.nextInt(1001, 1000001));
        }
        rejectsBeforePublishing(10000);
    }

    private void rejectsBeforePublishing(int size) {
        var enqueue = new TicketEnqueueUseCase(queue);
        var ids = Collections.nCopies(size, "T1");
        assertThrows(IllegalArgumentException.class, () -> enqueue.execute(new TicketEnqueueCommand(ids)),
                "Reject oversized batch before publishing, size=" + size);
        assertEquals(0, queue.waiting.size());
    }
}
