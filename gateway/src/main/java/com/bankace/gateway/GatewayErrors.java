package com.bankace.gateway;

import com.bankace.common.error.ApiError;
import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** 网关统一错误输出：ApiError JSON。 */
public final class GatewayErrors {
    public static final String UNAUTHENTICATED = "GW-4010";
    public static final String FORBIDDEN = "GW-4030";
    public static final String TOO_MANY_REQUESTS = "GW-4290";
    public static final String UNAVAILABLE = "GW-5030";

    private GatewayErrors() {}

    public static Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse res = exchange.getResponse();
        res.setStatusCode(status);
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body;
        try {
            body = EventJson.mapper().writeValueAsBytes(
                    ApiError.of(code, message, null, exchange.getRequest().getHeaders().getFirst(RequestIdGlobalFilter.HEADER)));
        } catch (JsonProcessingException e) {
            return Mono.error(e);
        }
        DataBuffer buf = res.bufferFactory().wrap(body);
        return res.writeWith(Mono.just(buf));
    }
}
