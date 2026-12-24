package com.rawanvil.harness.partner.application.query;

import com.rawanvil.harness.partner.domain.PartnerId;
import java.util.Optional;

public interface PartnerReader {
    Optional<PartnerView> find(PartnerId id);
}
