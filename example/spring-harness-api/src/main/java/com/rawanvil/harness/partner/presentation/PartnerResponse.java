package com.rawanvil.harness.partner.presentation;

import com.rawanvil.harness.partner.application.query.PartnerView;
import java.util.UUID;

record PartnerResponse(UUID id, String name) {
    static PartnerResponse from(PartnerView view) {
        return new PartnerResponse(view.id(), view.name());
    }
}
