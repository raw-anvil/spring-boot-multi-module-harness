package com.rawanvil.harness.supportcase.infra.messaging;

import com.rawanvil.harness.supportcase.application.command.TicketQueue;
import java.util.concurrent.ArrayBlockingQueue;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class MemoryTicketQueue implements TicketQueue {
    private final ArrayBlockingQueue<String> tickets = new ArrayBlockingQueue<>(100);

    public void publish(String ticket) {
        tickets.add(ticket);
    }

    public String take() {
        return tickets.remove();
    }
}
