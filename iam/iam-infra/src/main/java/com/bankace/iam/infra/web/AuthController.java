package com.bankace.iam.infra.web;

import com.bankace.iam.application.auth.AuthService;
import com.bankace.iam.application.auth.LoginResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {
    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record LogoutRequest(String refreshToken) {}

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public LoginResult login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return auth.login(req.username(), req.password(), clientIp(http), http.getHeader("User-Agent"));
    }

    @PostMapping("/refresh")
    public LoginResult refresh(@Valid @RequestBody RefreshRequest req) {
        return auth.refresh(req.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestBody(required = false) LogoutRequest req) {
        Jwt jwt = ((JwtAuthenticationToken) SecurityContextHolder.getContext().getAuthentication()).getToken();
        auth.logout(jwt.getId(), jwt.getExpiresAt(), jwt.getSubject(), req == null ? null : req.refreshToken());
    }

    /**
     * 客户端 IP：只信任网关写入的 X-Real-IP（网关以直连对端地址覆盖客户端自带值），缺失时回退 remote addr。
     * 不读取 X-Forwarded-For（可被客户端任意伪造）。
     */
    static String clientIp(HttpServletRequest r) {
        String realIp = r.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            String v = realIp.trim();
            return v.length() > 64 ? v.substring(0, 64) : v;
        }
        return r.getRemoteAddr();
    }
}
