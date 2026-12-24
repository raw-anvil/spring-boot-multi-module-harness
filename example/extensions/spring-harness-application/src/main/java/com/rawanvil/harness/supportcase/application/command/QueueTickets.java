package com.rawanvil.harness.supportcase.application.command;

import java.util.List;

public record QueueTickets(List<String> ids) {
    public QueueTickets {
        ids = List.copyOf(ids);
    }
}
