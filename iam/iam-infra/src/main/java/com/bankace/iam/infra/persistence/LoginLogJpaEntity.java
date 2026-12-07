package com.bankace.iam.infra.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(schema = "iam", name = "iam_login_log")
public class LoginLogJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Instant at;
    private String username;
    private String ip;
    @Column(name = "user_agent")
    private String userAgent;
    private boolean success;
    @Column(name = "failure_reason")
    private String failureReason;

    protected LoginLogJpaEntity() {}

    /** username 截断到 64、userAgent 截断到 512（列宽）。 */
    public LoginLogJpaEntity(String username, String ip, String userAgent, boolean success, String failureReason) {
        this.at = Instant.now();
        this.username = username == null || username.length() <= 64 ? username : username.substring(0, 64);
        this.ip = ip;
        this.userAgent = userAgent == null || userAgent.length() <= 512 ? userAgent : userAgent.substring(0, 512);
        this.success = success;
        this.failureReason = failureReason;
    }

    public Long getId() { return id; }
    public Instant getAt() { return at; }
    public String getUsername() { return username; }
    public String getIp() { return ip; }
    public String getUserAgent() { return userAgent; }
    public boolean isSuccess() { return success; }
    public String getFailureReason() { return failureReason; }
}
