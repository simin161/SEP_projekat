CREATE TABLE merchant (
    id                 UUID         PRIMARY KEY,
    merchant_id        VARCHAR(64)  NOT NULL UNIQUE,
    name               VARCHAR(255) NOT NULL,
    api_secret_enc     BYTEA        NOT NULL,
    status             VARCHAR(255) NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    webhook_url        VARCHAR(2048) NOT NULL,
    success_url        VARCHAR(2048) NOT NULL,
    failed_url         VARCHAR(2048) NOT NULL,
    error_url          VARCHAR(2048) NOT NULL,
    rate_limit_per_min INTEGER      NOT NULL DEFAULT 600 CHECK (rate_limit_per_min > 0),
    created_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE psp_user (
    id                   UUID         PRIMARY KEY,
    merchant_id          UUID         REFERENCES merchant (id),
    email                VARCHAR(255) NOT NULL UNIQUE,
    password_hash        VARCHAR(255) NOT NULL,
    role                 VARCHAR(255) NOT NULL CHECK (role IN ('SUPER_ADMIN', 'MERCHANT_ADMIN')),
    must_change_password BOOLEAN      NOT NULL DEFAULT TRUE,
    mfa_enabled          BOOLEAN      NOT NULL DEFAULT FALSE,
    mfa_secret_enc       BYTEA,
    last_totp_step       BIGINT,
    failed_logins        INTEGER      NOT NULL DEFAULT 0 CHECK (failed_logins >= 0),
    locked_until         TIMESTAMP(6) WITH TIME ZONE,
    created_at           TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CHECK ((role = 'SUPER_ADMIN' AND merchant_id IS NULL)
        OR (role = 'MERCHANT_ADMIN' AND merchant_id IS NOT NULL))
);

CREATE INDEX idx_psp_user_merchant ON psp_user (merchant_id);

CREATE TABLE password_history (
    id            UUID         PRIMARY KEY,
    user_id       UUID         NOT NULL REFERENCES psp_user (id),
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_password_history_user ON password_history (user_id, created_at DESC);

CREATE TABLE plugin (
    id                    UUID          PRIMARY KEY,
    code                  VARCHAR(64)   NOT NULL UNIQUE,
    base_url              VARCHAR(2048) NOT NULL,
    mtls_cert_fingerprint VARCHAR(255),
    version               VARCHAR(64),
    status                VARCHAR(255)  NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    registered_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE payment_method (
    id         UUID         PRIMARY KEY,
    code       VARCHAR(64)  NOT NULL UNIQUE,
    name       VARCHAR(255) NOT NULL,
    plugin_id  UUID         NOT NULL REFERENCES plugin (id),
    currencies VARCHAR(3)[] NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_payment_method_plugin ON payment_method (plugin_id);

CREATE TABLE merchant_method (
    merchant_id          UUID         NOT NULL REFERENCES merchant (id),
    method_id            UUID         NOT NULL REFERENCES payment_method (id),
    active               BOOLEAN      NOT NULL DEFAULT FALSE,
    provider_merchant_id VARCHAR(255),
    config_enc           BYTEA,
    PRIMARY KEY (merchant_id, method_id)
);

CREATE TABLE audit_log (
    id            BIGSERIAL    PRIMARY KEY,
    actor_user_id UUID,
    actor_type    VARCHAR(255) NOT NULL CHECK (actor_type IN ('USER', 'SERVICE')),
    action        VARCHAR(255) NOT NULL,
    entity_type   VARCHAR(255),
    entity_id     VARCHAR(255),
    result        VARCHAR(255) NOT NULL CHECK (result IN ('SUCCESS', 'FAILURE')),
    source_ip     VARCHAR(64),
    details       JSONB,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_log_created_at ON audit_log (created_at DESC);
CREATE INDEX idx_audit_log_actor ON audit_log (actor_user_id, created_at DESC);

REVOKE UPDATE, DELETE, TRUNCATE ON audit_log FROM PUBLIC, CURRENT_USER;
