package com.rawanvil.harness.partner.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PartnerNormalizeUseCaseTest {
    @Test
    void stripsSpaces() {
        assertEquals(List.of("Ada"), normalized());
    }

    private List<String> normalized() {
        return new PartnerNormalizeUseCase().execute(List.of(" Ada "));
    }
}
