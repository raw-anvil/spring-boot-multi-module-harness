package com.rawanvil.harness.partner.application.query;

import com.rawanvil.harness.partner.domain.PartnerId;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PartnerGetUseCase {
    private final PartnerReader reader;

    public PartnerGetUseCase(PartnerReader reader) {
        this.reader = reader;
    }

    @Transactional(readOnly = true)
    public Optional<PartnerView> execute(PartnerGetQuery query) {
        return reader.find(new PartnerId(query.id()));
    }
}
