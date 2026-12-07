-- 参考数据 ---------------------------------------------------------------
CREATE TABLE currency (
    code     varchar(3) PRIMARY KEY,
    decimals int            NOT NULL,
    usd_per  numeric(20, 10) NOT NULL   -- 1 单位该币种折合多少 USD
);

CREATE TABLE currency_pair (
    pair          varchar(7) PRIMARY KEY,
    base_ccy      varchar(3)     NOT NULL REFERENCES currency (code),
    term_ccy      varchar(3)     NOT NULL REFERENCES currency (code),
    mid           numeric(20, 8) NOT NULL,
    pip           numeric(20, 8) NOT NULL,
    one_side_pips int            NOT NULL
);

CREATE TABLE holiday (
    holiday_date date        NOT NULL,
    currency     varchar(3)  NOT NULL,   -- '*' = 全部币种
    name         varchar(100) NOT NULL,
    PRIMARY KEY (holiday_date, currency)
);

CREATE TABLE counterparty (
    code     varchar(32) PRIMARY KEY,
    name     varchar(100) NOT NULL,
    bic      varchar(11)  NOT NULL,
    resident boolean      NOT NULL
);

CREATE TABLE counterparty_balance (
    counterparty_code varchar(32)    NOT NULL REFERENCES counterparty (code),
    currency          varchar(3)     NOT NULL REFERENCES currency (code),
    balance           numeric(20, 2) NOT NULL,
    version           bigint         NOT NULL DEFAULT 0,
    PRIMARY KEY (counterparty_code, currency)
);

CREATE TABLE nostro_account (
    currency      varchar(3) PRIMARY KEY REFERENCES currency (code),
    correspondent varchar(100)   NOT NULL,
    account_no    varchar(64)    NOT NULL,
    balance       numeric(20, 2) NOT NULL,
    version       bigint         NOT NULL DEFAULT 0
);

CREATE TABLE gl_account (
    code        varchar(16)  NOT NULL,
    currency    varchar(3)   NOT NULL REFERENCES currency (code),
    name        varchar(100) NOT NULL,
    normal_side varchar(1)   NOT NULL CHECK (normal_side IN ('D', 'C')),
    PRIMARY KEY (code, currency)
);

-- 限额 / 合同 ------------------------------------------------------------
CREATE TABLE limit_line (
    id           bigserial PRIMARY KEY,
    level        varchar(20)    NOT NULL,
    ref_key      varchar(64)    NOT NULL,
    name         varchar(100)   NOT NULL,
    limit_amount numeric(20, 2) NOT NULL,
    used_amount  numeric(20, 2) NOT NULL DEFAULT 0,
    version      bigint         NOT NULL DEFAULT 0,
    UNIQUE (level, ref_key)
);

CREATE TABLE purpose_contract (
    contract_no       varchar(64) PRIMARY KEY,
    counterparty_code varchar(32)    NOT NULL REFERENCES counterparty (code),
    purpose_code      varchar(16)    NOT NULL,
    purpose_name      varchar(100)   NOT NULL,
    status            varchar(20)    NOT NULL CHECK (status IN ('REGISTERED', 'VERIFIED', 'PENDING_DOCS')),
    amount_usd        numeric(20, 2) NOT NULL,
    used_usd          numeric(20, 2) NOT NULL DEFAULT 0,
    version           bigint         NOT NULL DEFAULT 0
);

-- 成交 -------------------------------------------------------------------
CREATE SEQUENCE deal_no_seq START 1;

CREATE TABLE deal (
    deal_no            varchar(32) PRIMARY KEY,
    product            varchar(16)    NOT NULL,
    side               varchar(4)     NOT NULL CHECK (side IN ('BUY', 'SELL')),
    pair               varchar(7)     NOT NULL,
    base_ccy           varchar(3)     NOT NULL,
    term_ccy           varchar(3)     NOT NULL,
    notional           numeric(20, 2) NOT NULL,
    mid                numeric(20, 8) NOT NULL,
    bid                numeric(20, 8) NOT NULL,
    offer              numeric(20, 8) NOT NULL,
    spread_method      varchar(8)     NOT NULL CHECK (spread_method IN ('PIPS', 'PERCENT')),
    spread_value       numeric(20, 8) NOT NULL,
    effective_spread   numeric(20, 8) NOT NULL,
    client_rate        numeric(20, 8) NOT NULL,
    counter_amount     numeric(20, 2) NOT NULL,
    spread_income      numeric(20, 2) NOT NULL,
    deviation_pct      numeric(10, 4) NOT NULL,
    usd_equivalent     numeric(20, 2) NOT NULL,
    counterparty_code  varchar(32)    NOT NULL REFERENCES counterparty (code),
    trade_date         date           NOT NULL,
    value_date         date           NOT NULL,
    book               varchar(32)    NOT NULL,
    contract_no        varchar(64),
    deviation_reason   varchar(500),
    screening_result   varchar(32)    NOT NULL DEFAULT 'NOT_PERFORMED',
    status             varchar(16)    NOT NULL CHECK (status IN ('PENDING_REVIEW', 'ACTIVE', 'REJECTED')),
    maker_id           varchar(64)    NOT NULL,
    maker_name         varchar(100)   NOT NULL,
    checker_id         varchar(64),
    checker_name       varchar(100),
    approved_at        timestamptz,
    reject_reason      varchar(500),
    created_at         timestamptz    NOT NULL DEFAULT now(),
    version            bigint         NOT NULL DEFAULT 0
);
CREATE INDEX idx_deal_status ON deal (status);

CREATE TABLE deal_audit (
    id        bigserial PRIMARY KEY,
    deal_no   varchar(32)  NOT NULL REFERENCES deal (deal_no),
    at        timestamptz  NOT NULL DEFAULT now(),
    user_id   varchar(64)  NOT NULL,
    user_name varchar(100) NOT NULL,
    role      varchar(64)  NOT NULL,
    action    varchar(16)  NOT NULL CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT')),
    comment   varchar(500)
);
CREATE INDEX idx_deal_audit_deal_no ON deal_audit (deal_no);

CREATE TABLE limit_usage (
    id         bigserial PRIMARY KEY,
    limit_id   bigint         NOT NULL REFERENCES limit_line (id),
    deal_no    varchar(32)    NOT NULL REFERENCES deal (deal_no),
    amount     numeric(20, 2) NOT NULL,
    usage_type varchar(8)     NOT NULL CHECK (usage_type IN ('CONSUME', 'RELEASE')),
    created_at timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX idx_limit_usage_deal_no ON limit_usage (deal_no);

CREATE TABLE contract_deal_link (
    contract_no varchar(64)    NOT NULL REFERENCES purpose_contract (contract_no),
    deal_no     varchar(32)    NOT NULL REFERENCES deal (deal_no),
    amount_usd  numeric(20, 2) NOT NULL,
    PRIMARY KEY (contract_no, deal_no)
);

-- 记账 / 头寸 / 报文 -----------------------------------------------------
CREATE TABLE journal_entry (
    id           bigserial PRIMARY KEY,
    deal_no      varchar(32)    NOT NULL REFERENCES deal (deal_no),
    line_no      int            NOT NULL,
    entry_date   date           NOT NULL,
    account_code varchar(16)    NOT NULL,
    account_name varchar(100)   NOT NULL,
    currency     varchar(3)     NOT NULL,
    dc           varchar(1)     NOT NULL CHECK (dc IN ('D', 'C')),
    amount       numeric(20, 2) NOT NULL,
    memo         varchar(200)
);
CREATE INDEX idx_journal_entry_deal_no ON journal_entry (deal_no);
CREATE INDEX idx_journal_entry_account_ccy ON journal_entry (account_code, currency);

CREATE TABLE position (
    currency varchar(3) PRIMARY KEY REFERENCES currency (code),
    amount   numeric(20, 2) NOT NULL DEFAULT 0,
    version  bigint         NOT NULL DEFAULT 0
);

CREATE TABLE mt_message (
    ref        varchar(32) PRIMARY KEY,
    deal_no    varchar(32) NOT NULL REFERENCES deal (deal_no),
    msg_type   varchar(8)  NOT NULL,
    status     varchar(16) NOT NULL CHECK (status IN ('PENDING_SEND')),
    body       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_mt_message_deal_no ON mt_message (deal_no);
