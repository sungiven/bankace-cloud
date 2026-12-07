package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(schema = "treasury", name = "deal_audit")
public class DealAuditEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String dealNo;
    private Instant at;
    private String userId;
    private String userName;
    private String role;
    private String action;
    private String comment;

    protected DealAuditEntity() {}

    public DealAuditEntity(String dealNo, Instant at, String userId, String userName, String role, String action,
            String comment) {
        this.dealNo = dealNo;
        this.at = at;
        this.userId = userId;
        this.userName = userName;
        this.role = role;
        this.action = action;
        this.comment = comment;
    }

    public Long getId() { return id; }
    public String getDealNo() { return dealNo; }
    public Instant getAt() { return at; }
    public String getUserId() { return userId; }
    public String getUserName() { return userName; }
    public String getRole() { return role; }
    public String getAction() { return action; }
    public String getComment() { return comment; }
}
