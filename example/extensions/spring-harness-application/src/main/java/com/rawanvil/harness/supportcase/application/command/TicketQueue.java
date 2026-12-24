package com.rawanvil.harness.supportcase.application.command;

public interface TicketQueue {
    void publish(String ticket);

    String take();
}
