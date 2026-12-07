package com.bankace.treasury.infra.trading;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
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
        return service.quote(req);
    }
}
