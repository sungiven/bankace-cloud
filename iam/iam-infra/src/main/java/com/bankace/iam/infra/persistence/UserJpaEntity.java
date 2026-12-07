package com.bankace.iam.infra.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(schema = "iam", name = "iam_user")
public class UserJpaEntity {
    @Id
    private String id;
    @Column(name = "emp_no")
    private String empNo;
    private String name;
    private String username;
    @Column(name = "password_hash")
    private String passwordHash;
    private String department;
    private String status;
    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    protected UserJpaEntity() {}

    public String getId() { return id; }
    public String getEmpNo() { return empNo; }
    public String getName() { return name; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDepartment() { return department; }
    public String getStatus() { return status; }
    public boolean isActive() { return "ACTIVE".equals(status); }
    public Instant getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(Instant lastLoginAt) { this.lastLoginAt = lastLoginAt; }
}
