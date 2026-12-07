package com.bankace.treasury.infra.web;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.treasury.application.quote.QuoteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class QuoteController {
    private final QuoteService service;

    public QuoteController(QuoteService service) {
        this.service = service;
    }

    @PostMapping("/quotes")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.OPERATE)
    public QuoteResponse quote(@Valid @RequestBody QuoteRequest req) {
        return QuoteResponse.of(service.quote(req.toTerms()));
    }
}
