package com.bankace.treasury.infra.distributed;

import com.bankace.treasury.application.command.LimitResult;
import com.bankace.treasury.application.command.ReserveLimitCommand;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** 微服务形态下调用独立的 limit-service。 */
@FeignClient(name = "limit-service")
public interface LimitFeignClient {

    @PostMapping("/api/limits/reserve")
    LimitResult reserve(@RequestBody ReserveLimitCommand cmd);
}
