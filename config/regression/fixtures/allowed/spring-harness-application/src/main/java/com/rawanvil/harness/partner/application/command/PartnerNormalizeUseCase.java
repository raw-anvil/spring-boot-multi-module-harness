package com.rawanvil.harness.partner.application.command;

import java.util.List;

class PartnerNormalizeUseCase {
    public List<String> execute(List<String> names) {
        return names.stream().map(this::normalize).toList();
    }

    private String normalize(String name) {
        return name.strip();
    }
}
