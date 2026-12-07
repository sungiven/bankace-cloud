-- 监控流水：每笔被监控的成交一行
CREATE TABLE monitored_txn (
    id            bigserial PRIMARY KEY,
    source_ref    varchar(64)   NOT NULL UNIQUE,
    source_type   varchar(32)   NOT NULL,
    subject_code  varchar(64)   NOT NULL,
    trade_date    date          NOT NULL,
    product       varchar(32),
    side          varchar(16),
    pair          varchar(16),
    notional      numeric(20,2) NOT NULL,
    notional_ccy  varchar(8),
    usd_amount    numeric(20,2) NOT NULL,
    value_date    date,
    event_id      varchar(64),
    received_at   timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_monitored_txn_subject_date ON monitored_txn (subject_code, trade_date);

-- 规则配置
CREATE TABLE monitoring_rule (
    code        varchar(32)  PRIMARY KEY,
    name        varchar(64)  NOT NULL,
    category    varchar(32)  NOT NULL,
    action      varchar(16)  NOT NULL,
    severity    varchar(16)  NOT NULL,
    enabled     boolean      NOT NULL DEFAULT true,
    params      jsonb        NOT NULL,
    updated_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    version     bigint       NOT NULL DEFAULT 0
);

-- 规则命中记录（含仅记录类）
CREATE TABLE rule_hit (
    id        bigserial PRIMARY KEY,
    txn_id    bigint      NOT NULL REFERENCES monitored_txn (id),
    rule_code varchar(32) NOT NULL REFERENCES monitoring_rule (code),
    hit_at    timestamptz NOT NULL DEFAULT now(),
    details   jsonb,
    CONSTRAINT uq_rule_hit UNIQUE (txn_id, rule_code)
);

-- 告警
CREATE SEQUENCE alert_no_seq START 1;
CREATE TABLE alert (
    id               bigserial PRIMARY KEY,
    alert_no         varchar(32)   NOT NULL UNIQUE,
    rule_code        varchar(32)   NOT NULL REFERENCES monitoring_rule (code),
    subject_code     varchar(64)   NOT NULL,
    severity         varchar(16)   NOT NULL,
    status           varchar(16)   NOT NULL,
    total_usd_amount numeric(20,2) NOT NULL DEFAULT 0,
    txn_count        integer       NOT NULL DEFAULT 0,
    assignee_id      varchar(64),
    assignee_name    varchar(64),
    disposition      varchar(1000),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 0
);
CREATE INDEX idx_alert_rule_subject_status ON alert (rule_code, subject_code, status);
CREATE INDEX idx_alert_status_created ON alert (status, created_at);

-- 告警与流水关联
CREATE TABLE alert_txn (
    id       bigserial PRIMARY KEY,
    alert_id bigint NOT NULL REFERENCES alert (id),
    txn_id   bigint NOT NULL REFERENCES monitored_txn (id),
    CONSTRAINT uq_alert_txn UNIQUE (alert_id, txn_id)
);
CREATE INDEX idx_alert_txn_txn ON alert_txn (txn_id);

-- 处置审计轨迹
CREATE TABLE alert_action (
    id         bigserial PRIMARY KEY,
    alert_id   bigint       NOT NULL REFERENCES alert (id),
    action     varchar(16)  NOT NULL,
    actor_id   varchar(64),
    actor_name varchar(64),
    role       varchar(64),
    comment    varchar(1000),
    at         timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_alert_action_alert ON alert_action (alert_id, at);
