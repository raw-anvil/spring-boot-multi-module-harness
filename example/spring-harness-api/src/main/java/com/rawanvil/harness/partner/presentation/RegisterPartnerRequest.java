package com.rawanvil.harness.partner.presentation;

import com.rawanvil.harness.partner.application.command.RegisterPartnerCommand;
import jakarta.validation.constraints.NotNull;

record RegisterPartnerRequest(@NotNull String name) {
    RegisterPartnerCommand toCommand() {
        return new RegisterPartnerCommand(name);
    }
}
