package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import org.springframework.data.domain.Persistable;

@Entity
@Table(schema = "treasury", name = "mt_message")
public class MtMessageEntity implements Persistable<String> {
    @Id
    private String ref;
    private String dealNo;
    private String msgType;
    private String status;
    private String body;
    private Instant createdAt;
    @Transient
    private boolean isNew;

    protected MtMessageEntity() {}

    public MtMessageEntity(String ref, String dealNo, String msgType, String status, String body, Instant createdAt) {
        this.ref = ref;
        this.dealNo = dealNo;
        this.msgType = msgType;
        this.status = status;
        this.body = body;
        this.createdAt = createdAt;
        this.isNew = true;
    }

    @Override public String getId() { return ref; }
    @Override public boolean isNew() { return isNew; }

    @PostPersist
    @PostLoad
    void markNotNew() { this.isNew = false; }

    public String getRef() { return ref; }
    public String getDealNo() { return dealNo; }
    public String getMsgType() { return msgType; }
    public String getStatus() { return status; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
}
