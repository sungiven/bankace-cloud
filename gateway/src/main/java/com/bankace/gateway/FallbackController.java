package com.bankace.gateway;

import com.bankace.common.error.ApiError;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 熔断降级终点：任意 HTTP 方法（含 POST）均返回 503 / GW-5030。 */
@RestController
public class FallbackController {

    @RequestMapping("/fallback/{id}")
    public ResponseEntity<ApiError> fallback(@PathVariable String id,
            @RequestHeader(value = RequestIdGlobalFilter.HEADER, required = false) String requestId) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiError.of(GatewayErrors.UNAVAILABLE, "下游服务暂不可用：" + id, Map.of("service", id), requestId));
    }
}
