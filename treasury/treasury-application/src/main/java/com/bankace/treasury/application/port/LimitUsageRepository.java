package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.limits.LimitUsage;

/** 出站端口：限额占用流水。 */
public interface LimitUsageRepository {
    void save(LimitUsage usage);
}
