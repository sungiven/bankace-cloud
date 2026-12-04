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
CREATE INDEX idx_outbox_event_key_seq ON outbox_event (topic, msg_key, seq);
