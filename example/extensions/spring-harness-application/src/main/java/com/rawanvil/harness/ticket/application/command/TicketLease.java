package com.rawanvil.harness.ticket.application.command;

public record TicketLease(long sequence, String ticket, String token, java.time.LocalDateTime claimedAt) {
    void guard(Runnable work, java.util.function.Consumer<TicketLease> onFailure) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            onFailure.accept(this);
            throw failure;
        }
    }
}
