package com.bankace.treasury.trading;

import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class DealController {
    private final DealService service;

    public DealController(DealService service) {
        this.service = service;
    }

    @PostMapping("/deals")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.OPERATE)
    public DealView submit(@Valid @RequestBody SubmitDealRequest req) {
        return service.view(service.submit(req, CurrentUsers.current()));
    }

    @PostMapping("/deals/{dealNo}/reject")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.APPROVE)
    public DealView reject(@PathVariable String dealNo, @Valid @RequestBody RejectDealRequest req) {
        return service.view(service.reject(dealNo, req.reason(), CurrentUsers.current()));
    }
}
