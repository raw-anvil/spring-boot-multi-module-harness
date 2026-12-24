package com.rawanvil.harness.partner.application.command;

import com.rawanvil.harness.partner.domain.Partner;
import com.rawanvil.harness.partner.domain.PartnerId;
import com.rawanvil.harness.partner.domain.PartnerRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegisterPartnerUseCase {
    private final PartnerRepository repository;

    public RegisterPartnerUseCase(PartnerRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public UUID execute(RegisterPartnerCommand command) {
        var partner = new Partner(new PartnerId(UUID.randomUUID()), command.name());
        repository.save(partner);
        return partner.id().value();
    }
}
