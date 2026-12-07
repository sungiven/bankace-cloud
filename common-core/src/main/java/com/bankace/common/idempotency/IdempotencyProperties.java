package com.bankace.common.idempotency;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 消费幂等配置：{@code bankace.idempotency.schemas} 为消费者名 → processed_event 所在 schema。 */
@ConfigurationProperties("bankace.idempotency")
public class IdempotencyProperties {
    private Map<String, String> schemas = new LinkedHashMap<>();

    public Map<String, String> getSchemas() { return schemas; }
    public void setSchemas(Map<String, String> schemas) { this.schemas = schemas; }
}
