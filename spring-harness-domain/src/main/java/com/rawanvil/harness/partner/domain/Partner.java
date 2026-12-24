package com.rawanvil.harness.partner.domain;

import java.util.Objects;

public record Partner(PartnerId id, String name) {
    public Partner {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
    }
}
