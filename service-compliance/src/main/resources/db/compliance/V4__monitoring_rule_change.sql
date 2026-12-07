-- 规则变更历史（裁决 AA）：每次 PUT /rules/{code} 在同一事务内写一行，记录变更前后的开关与参数及操作人
CREATE TABLE monitoring_rule_change (
    id          bigserial    PRIMARY KEY,
    rule_code   varchar(32)  NOT NULL REFERENCES monitoring_rule (code),
    old_enabled boolean      NOT NULL,
    old_params  jsonb        NOT NULL,
    new_enabled boolean      NOT NULL,
    new_params  jsonb        NOT NULL,
    actor_id    varchar(64),
    actor_name  varchar(64),
    at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_monitoring_rule_change_rule ON monitoring_rule_change (rule_code, at DESC, id DESC);
