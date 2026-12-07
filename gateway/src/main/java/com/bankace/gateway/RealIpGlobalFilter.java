package com.bankace.gateway;

import java.net.InetSocketAddress;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 对所有路由请求设置 X-Real-IP = 直连对端地址，<b>覆盖</b>客户端自带的同名头（防伪造）。
 * 下游（如 IAM 登录日志）只信任该头；对端地址未知时移除该头，下游回退到自身看到的 remote addr。
 */
@Component
public class RealIpGlobalFilter implements GlobalFilter, Ordered {
    public static final String HEADER = "X-Real-IP";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        InetSocketAddress addr = exchange.getRequest().getRemoteAddress();
        String ip = addr == null || addr.getAddress() == null ? null : addr.getAddress().getHostAddress();
        ServerHttpRequest req = exchange.getRequest().mutate().headers(h -> {
            h.remove(HEADER);
            if (ip != null) {
                h.set(HEADER, ip);
            }
        }).build();
        return chain.filter(exchange.mutate().request(req).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
