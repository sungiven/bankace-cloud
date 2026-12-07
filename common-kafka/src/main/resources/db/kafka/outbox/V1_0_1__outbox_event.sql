CREATE TABLE outbox_event (
    id              uuid PRIMARY KEY,
    seq             bigserial   NOT NULL UNIQUE,  -- 全局递增序号，保证同事务/同 key 的发布顺序
    topic           text        NOT NULL,
    msg_key         text        NOT NULL,
    event_type      text        NOT NULL,
    payload         jsonb       NOT NULL,
    status          text        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts        int         NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    created_at      timestamptz NOT NULL DEFAULT now(),
    sent_at         timestamptz,
    last_error      text
);
CREATE INDEX idx_outbox_event_status_next ON outbox_event (status, next_attempt_at);
-- 队头阻塞检查：只索引未 SENT 的行，SENT 行不论累积多少都不影响扫描
CREATE INDEX idx_outbox_event_key_seq_unsent ON outbox_event (topic, msg_key, seq) WHERE status <> 'SENT';
-- 外层候选行扫描
CREATE INDEX idx_outbox_event_pending_seq ON outbox_event (seq) WHERE status = 'PENDING';
