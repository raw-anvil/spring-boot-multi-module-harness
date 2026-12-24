package com.rawanvil.harness.partner.domain;

import java.util.Objects;
import java.util.UUID;

public record PartnerId(UUID value) {
    public PartnerId {
        Objects.requireNonNull(value);
    }
}
