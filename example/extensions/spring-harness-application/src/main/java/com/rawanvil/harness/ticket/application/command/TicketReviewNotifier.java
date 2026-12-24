package com.rawanvil.harness.ticket.application.command;

public interface TicketReviewNotifier {
    void submit(String ticket, String draft);
}
