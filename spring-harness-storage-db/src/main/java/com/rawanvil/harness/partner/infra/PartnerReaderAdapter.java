package com.rawanvil.harness.partner.infra;

import com.rawanvil.harness.partner.application.query.PartnerReader;
import com.rawanvil.harness.partner.application.query.PartnerView;
import com.rawanvil.harness.partner.domain.PartnerId;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class PartnerReaderAdapter implements PartnerReader {
    private final EntityManager entities;

    PartnerReaderAdapter(EntityManager entities) {
        this.entities = entities;
    }

    @Override
    public Optional<PartnerView> find(PartnerId id) {
        return entities.createQuery("select p.id, p.name from PartnerEntity p where p.id = :id", PartnerView.class)
                .setParameter("id", id.value())
                .getResultList()
                .stream()
                .findFirst();
    }
}
