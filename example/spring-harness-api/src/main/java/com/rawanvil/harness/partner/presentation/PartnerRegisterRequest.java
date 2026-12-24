package com.rawanvil.harness.partner.presentation;

import com.rawanvil.harness.partner.application.command.PartnerRegisterCommand;
import jakarta.validation.constraints.NotNull;

record PartnerRegisterRequest(@NotNull String name) {
    PartnerRegisterCommand toCommand() {
        return new PartnerRegisterCommand(name);
    }
}
