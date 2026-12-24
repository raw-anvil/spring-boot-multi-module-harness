package com.rawanvil.harness.partner.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PartnerTest {
    @Test
    void retainsInputWithoutApplyingBusinessPolicies() {
        var id = new PartnerId(UUID.randomUUID());
        var partner = new Partner(id, "Sample");
        assertEquals("Sample", partner.name());
        assertEquals(id, partner.id());
    }

    @Test
    void requiresIdentityAndPayload() {
        var id = new PartnerId(UUID.randomUUID());
        assertThrows(NullPointerException.class, () -> new Partner(null, "Sample"));
        assertThrows(NullPointerException.class, () -> new Partner(id, null));
    }
}
