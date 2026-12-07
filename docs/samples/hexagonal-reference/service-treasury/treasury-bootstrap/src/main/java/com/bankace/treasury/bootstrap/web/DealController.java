package com.bankace.treasury.bootstrap.web;

import com.bankace.treasury.application.command.ConfirmDealCommand;
import com.bankace.treasury.application.usecase.ConfirmDealUseCase;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 触发成交确认用例的 REST 入口（演示用）。 */
@RestController
@RequestMapping("/api/deals")
public class DealController {

    private final ConfirmDealUseCase confirmDeal;

    public DealController(ConfirmDealUseCase confirmDeal) {
        this.confirmDeal = confirmDeal;
    }

    @PostMapping("/{no}/confirm")
    public String confirm(@PathVariable("no") String no) {
        confirmDeal.handle(new ConfirmDealCommand(no));
        return "confirmed " + no;
    }
}
