package com.bankace.monolith;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 单体形态的 X-Real-IP 防伪造（等同微服务形态网关的 {@code RealIpGlobalFilter}）：以直连对端地址
 * {@code request.getRemoteAddr()} <b>覆盖</b>客户端自带的 X-Real-IP；对端地址未知时移除该头，
 * 下游（IAM 登录日志）回退到 remote addr。X-Forwarded-For 与网关一致不做处理（下游不读取）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RealIpFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Real-IP";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String peer = request.getRemoteAddr();
        String ip = peer == null || peer.isBlank() ? null : peer;
        chain.doFilter(new RealIpRequest(request, ip), response);
    }

    static final class RealIpRequest extends HttpServletRequestWrapper {
        private final String ip;

        RealIpRequest(HttpServletRequest request, String ip) {
            super(request);
            this.ip = ip;
        }

        private static boolean isRealIp(String name) {
            return HEADER.equalsIgnoreCase(name);
        }

        @Override
        public String getHeader(String name) {
            return isRealIp(name) ? ip : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (isRealIp(name)) {
                return ip == null ? Collections.emptyEnumeration() : Collections.enumeration(List.of(ip));
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> names = new ArrayList<>();
            for (Enumeration<String> e = super.getHeaderNames(); e.hasMoreElements(); ) {
                String n = e.nextElement();
                if (!isRealIp(n)) names.add(n);
            }
            if (ip != null) names.add(HEADER);
            return Collections.enumeration(names);
        }
    }
}
