package com.rawanvil.harness.partner.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rawanvil.harness.partner.domain.Partner;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class PartnerRegisterUseCaseTest {
    @Test
    void returnsStoredIdentity() {
        var saved = new ArrayList<Partner>();
        var register = new PartnerRegisterUseCase(saved::add);
        var id = register.execute(new PartnerRegisterCommand("Sample"));
        assertEquals(1, saved.size());
        assertEquals(id, saved.getFirst().id().value());
        assertEquals("Sample", saved.getFirst().name());
    }
}
