-- 进程内投递（单体形态）的死信：非法事件 / 业务重试耗尽时记录原始信封 JSON 与异常，对应微服务形态的 DLT。
-- 微服务形态也会建出本表（无害，不写入）。
CREATE TABLE dead_letter_event (
    id        bigserial    PRIMARY KEY,
    consumer  text         NOT NULL,
    event_id  uuid,
    payload   jsonb        NOT NULL,
    error     text         NOT NULL,
    failed_at timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_dead_letter_event_event_id ON dead_letter_event (event_id);
