package com.rawanvil.harness.partner.infra;

import com.rawanvil.harness.partner.domain.Partner;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "partner")
class PartnerEntity {
    @Id
    private UUID id;
    @jakarta.persistence.Column(columnDefinition = "TEXT")
    private String name;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    protected PartnerEntity() {
    }

    PartnerEntity(Partner partner, LocalDateTime timestamp) {
        id = partner.id().value();
        name = partner.name();
        createdAt = timestamp;
        updatedAt = timestamp;
    }
}
