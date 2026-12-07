package com.bankace.treasury.infra.web;

import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.treasury.application.booking.BookingResult;
import com.bankace.treasury.application.booking.DealBookingService;
import com.bankace.treasury.application.deal.DealService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class DealController {
    private final DealService service;
    private final DealBookingService booking;

    public DealController(DealService service, DealBookingService booking) {
        this.service = service;
        this.booking = booking;
    }

    @PostMapping("/deals")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.OPERATE)
    public DealView submit(@Valid @RequestBody SubmitDealRequest req) {
        return DealView.of(service.details(service.submit(req.toCommand(), CurrentUsers.current())));
    }

    @PostMapping("/deals/{dealNo}/reject")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.APPROVE)
    public DealView reject(@PathVariable String dealNo, @Valid @RequestBody RejectDealRequest req) {
        return DealView.of(service.details(service.reject(dealNo, req.reason(), CurrentUsers.current())));
    }

    /** 复核批准：同事务级联记账（见 DealBookingService）。意见可选。 */
    @PostMapping("/deals/{dealNo}/approve")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.APPROVE)
    public ApproveDealResponse approve(@PathVariable String dealNo,
            @Valid @RequestBody(required = false) ApproveDealRequest req) {
        BookingResult r = booking.approve(dealNo, req == null ? null : req.comment(), CurrentUsers.current());
        return new ApproveDealResponse(r.dealNo(), r.journalLines(), r.mt300Ref(),
                "生成 " + r.journalLines() + " 条会计分录、MT300 报文 " + r.mt300Ref() + "，更新头寸与限额占用");
    }

    public record ApproveDealRequest(@Size(max = 500) String comment) {}

    public record ApproveDealResponse(String dealNo, int journalLines, String mt300Ref, String message) {}
}
