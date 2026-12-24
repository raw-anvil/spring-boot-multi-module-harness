package com.rawanvil.harness.ticket.infra.messaging;

import com.rawanvil.harness.ticket.application.command.TicketQueue;
import java.util.concurrent.ArrayBlockingQueue;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("extension-demo")
public class TicketMemoryQueue implements TicketQueue {
    private final ArrayBlockingQueue<String> tickets = new ArrayBlockingQueue<>(100);

    public void publish(String ticket) {
        tickets.add(ticket);
    }

    public String take() {
        return tickets.remove();
    }
}
