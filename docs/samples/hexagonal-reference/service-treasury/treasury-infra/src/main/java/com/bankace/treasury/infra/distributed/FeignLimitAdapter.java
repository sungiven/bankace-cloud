package com.bankace.treasury.infra.distributed;

import com.bankace.treasury.application.command.LimitResult;
import com.bankace.treasury.application.command.ReserveLimitCommand;
import com.bankace.treasury.application.port.LimitPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 微服务适配器：占额跨网络调 limit-service。业务层对此无感。
 */
@Component
@ConditionalOnProperty(name = "app.topology", havingValue = "distributed")
public class FeignLimitAdapter implements LimitPort {

    private final LimitFeignClient client;

    public FeignLimitAdapter(LimitFeignClient client) {
        this.client = client;
    }

    @Override
    public LimitResult reserve(ReserveLimitCommand cmd) {
        return client.reserve(cmd);
    }
}
