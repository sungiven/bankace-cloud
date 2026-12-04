package com.bankace.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * RequestRateLimiter 拒绝时只设置 429 并 setComplete()（空体）。
 * 此处包装响应：429 且尚无响应体时补写 ApiError(GW-4290)。
 */
@Component
public class RateLimitBodyGlobalFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpResponse original = exchange.getResponse();
        ServerHttpResponse decorated = new ServerHttpResponseDecorator(original) {
            @Override
            public Mono<Void> setComplete() {
                HttpStatusCode s = getStatusCode();
                if (s != null && s.value() == HttpStatus.TOO_MANY_REQUESTS.value() && !isCommitted()) {
                    return GatewayErrors.write(exchange.mutate().response(original).build(),
                            HttpStatus.TOO_MANY_REQUESTS, GatewayErrors.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试");
                }
                return super.setComplete();
            }
        };
        return chain.filter(exchange.mutate().response(decorated).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
