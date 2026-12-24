package com.rawanvil.harness.partner.presentation;

import com.rawanvil.harness.partner.application.command.PartnerRegisterUseCase;
import com.rawanvil.harness.partner.application.query.PartnerGetQuery;
import com.rawanvil.harness.partner.application.query.PartnerGetUseCase;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("local")
@RestController
@RequestMapping("/partners")
class PartnerController {
    private final PartnerRegisterUseCase register;
    private final PartnerGetUseCase get;

    PartnerController(PartnerRegisterUseCase register, PartnerGetUseCase get) {
        this.register = register;
        this.get = get;
    }

    @PostMapping
    ResponseEntity<PartnerResponse> register(@Valid @RequestBody PartnerRegisterRequest request) {
        var id = register.execute(request.toCommand());
        return ResponseEntity.status(HttpStatus.CREATED).body(new PartnerResponse(id, request.name()));
    }

    @GetMapping("/{id}")
    ResponseEntity<PartnerResponse> find(@PathVariable("id") UUID id) {
        var query = new PartnerGetQuery(id);
        return ResponseEntity.of(get.execute(query).map(PartnerResponse::from));
    }
}
