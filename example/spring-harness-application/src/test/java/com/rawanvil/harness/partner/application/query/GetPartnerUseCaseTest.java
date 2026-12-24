package com.rawanvil.harness.partner.application.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GetPartnerUseCaseTest {
    @Test
    void propagatesRequestedId() {
        var query = new GetPartnerQuery(UUID.randomUUID());
        var get = new GetPartnerUseCase(id -> Optional.of(new PartnerView(id.value(), "Sample")));
        assertEquals(query.id(), get.execute(query).orElseThrow().id());
    }

    @Test
    void preservesFailures() {
        var get = new GetPartnerUseCase(id -> {
            throw new IllegalStateException();
        });
        assertThrows(IllegalStateException.class, () -> get.execute(new GetPartnerQuery(UUID.randomUUID())));
    }
}
