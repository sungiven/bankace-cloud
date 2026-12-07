package com.bankace.treasury.application.port;

import com.bankace.treasury.application.command.LimitResult;
import com.bankace.treasury.application.command.ReserveLimitCommand;

/**
 * 限额端口。业务只认该接口；单体注入本地适配器、微服务注入 Feign 适配器。
 */
public interface LimitPort {
    LimitResult reserve(ReserveLimitCommand cmd);
}
