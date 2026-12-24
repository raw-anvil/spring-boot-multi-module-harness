package com.rawanvil.harness.ticket.application.command;

import java.time.LocalDateTime;
import java.util.function.Predicate;
import org.slf4j.LoggerFactory;

public record TicketLease(long sequence, String ticket, String token, LocalDateTime claimedAt, int attempt) {
    void guard(String operation, Runnable work, Predicate<TicketLease> onFailure) {
        var started = System.nanoTime();
        try {
            run(operation, work, started);
        } catch (RuntimeException failure) {
            log(operation, started, recover(onFailure, failure));
            throw failure;
        }
    }

    private void run(String operation, Runnable work, long started) {
        work.run();
        log(operation, started, "SUCCESS");
    }

    private String recover(Predicate<TicketLease> onFailure, RuntimeException original) {
        try {
            return onFailure.test(this) ? "FAILED" : "STALE";
        } catch (RuntimeException secondary) {
            original.addSuppressed(secondary);
            return "RECOVERY_FAILED";
        }
    }

    private void log(String operation, long started, String result) {
        LoggerFactory.getLogger(TicketLease.class).atInfo().addKeyValue("jobId", sequence)
                .addKeyValue("operation", operation).addKeyValue("attempt", attempt).addKeyValue("result", result)
                .addKeyValue("durationMs", (System.nanoTime() - started) / 1_000_000).log("Ticket work");
    }
}
