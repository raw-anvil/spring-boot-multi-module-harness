package com.rawanvil.harness.ticket.application.command;

public interface TicketQueue {
    void publish(String ticket);

    String take();
}
