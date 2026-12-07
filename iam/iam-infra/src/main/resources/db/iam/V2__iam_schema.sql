CREATE TABLE iam_user (
    id            VARCHAR(32) PRIMARY KEY,
    emp_no        VARCHAR(32)  NOT NULL UNIQUE,
    name          VARCHAR(64)  NOT NULL,
    username      VARCHAR(64)  NOT NULL UNIQUE,
    password_hash VARCHAR(100),
    department    VARCHAR(64),
    status        VARCHAR(16)  NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    last_login_at TIMESTAMPTZ
);

CREATE TABLE iam_role (
    code VARCHAR(32) PRIMARY KEY,
    name VARCHAR(64) NOT NULL
);

CREATE TABLE iam_user_role (
    user_id   VARCHAR(32) NOT NULL REFERENCES iam_user (id),
    role_code VARCHAR(32) NOT NULL REFERENCES iam_role (code),
    PRIMARY KEY (user_id, role_code)
);

CREATE TABLE iam_role_permission (
    role_code VARCHAR(32) NOT NULL REFERENCES iam_role (code),
    module    VARCHAR(16) NOT NULL,
    level     VARCHAR(16) NOT NULL CHECK (level IN ('NONE', 'VIEW', 'OPERATE', 'APPROVE', 'ADMIN')),
    PRIMARY KEY (role_code, module)
);

CREATE TABLE iam_login_log (
    id             BIGSERIAL PRIMARY KEY,
    at             TIMESTAMPTZ  NOT NULL,
    username       VARCHAR(64),
    ip             VARCHAR(64),
    user_agent     VARCHAR(512),
    success        BOOLEAN      NOT NULL,
    failure_reason VARCHAR(64)
);
CREATE INDEX idx_iam_login_log_at ON iam_login_log (at DESC);
