package com.rawanvil.harness.supportcase.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import org.junit.jupiter.api.Test;

class CreateDraftUseCaseTest {
    @Test
    void routesDraftToReview() {
        var inbox = new HashMap<String, String>();
        var useCase = new CreateDraftUseCase(id -> "refund", topic -> "Review " + topic, inbox::put);
        useCase.execute("T1");
        assertEquals("Review refund", inbox.get("T1"));
    }
}
