package com.rawanvil.harness.partner.infra;

import com.rawanvil.harness.partner.domain.Partner;
import com.rawanvil.harness.partner.domain.PartnerRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.stereotype.Repository;

@Repository
class PartnerRepositoryAdapter implements PartnerRepository {
    private final EntityManager entities;
    private final Clock clock;

    PartnerRepositoryAdapter(EntityManager entities, Clock clock) {
        this.entities = entities;
        this.clock = clock;
    }

    @Override
    public void save(Partner partner) {
        entities.persist(new PartnerEntity(partner, LocalDateTime.now(clock)));
    }
}
