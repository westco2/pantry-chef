-- 1주차: 사용자 · 가구 · 재료 사전 · 냉장고
-- 수량은 재료의 기본 단위(g · ml · 개)로만 저장한다.

CREATE TABLE app_user (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(50)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE household (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL,
    invite_code VARCHAR(16) NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE household_member (
    household_id BIGINT      NOT NULL REFERENCES household (id),
    user_id      BIGINT      NOT NULL REFERENCES app_user (id),
    role         VARCHAR(10) NOT NULL CHECK (role IN ('OWNER', 'MEMBER')),
    joined_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (household_id, user_id),
    -- 한 사람은 가구 하나에만 속한다.
    CONSTRAINT household_member_user_uq UNIQUE (user_id)
);

CREATE TABLE ingredient (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    canonical_name          VARCHAR(50) NOT NULL UNIQUE,
    category                VARCHAR(20) NOT NULL,
    unit_type               VARCHAR(10) NOT NULL CHECK (unit_type IN ('WEIGHT', 'VOLUME', 'COUNT')),
    default_shelf_life_days INT CHECK (default_shelf_life_days > 0),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ingredient_alias (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ingredient_id    BIGINT      NOT NULL REFERENCES ingredient (id),
    alias_normalized VARCHAR(80) NOT NULL UNIQUE,
    source           VARCHAR(10) NOT NULL CHECK (source IN ('SEED', 'AI', 'USER')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ingredient_alias_ingredient_idx ON ingredient_alias (ingredient_id);

CREATE TABLE pantry_lot (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id       BIGINT         NOT NULL REFERENCES household (id),
    ingredient_id      BIGINT         NOT NULL REFERENCES ingredient (id),
    created_by_user_id BIGINT         NOT NULL REFERENCES app_user (id),
    qty_initial        NUMERIC(12, 3) NOT NULL CHECK (qty_initial > 0),
    qty_remaining      NUMERIC(12, 3) NOT NULL CHECK (qty_remaining >= 0),
    purchased_at       DATE           NOT NULL,
    expires_at         DATE,
    source             VARCHAR(10)    NOT NULL CHECK (source IN ('RECEIPT', 'MANUAL')),
    status             VARCHAR(10)    NOT NULL CHECK (status IN ('ACTIVE', 'USED_UP', 'DISCARDED')),
    closed_at          TIMESTAMPTZ,
    version            BIGINT         NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX pantry_lot_household_status_expires_idx ON pantry_lot (household_id, status, expires_at);

CREATE TABLE pantry_event (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    lot_id     BIGINT         NOT NULL REFERENCES pantry_lot (id),
    user_id    BIGINT         NOT NULL REFERENCES app_user (id),
    type       VARCHAR(10)    NOT NULL CHECK (type IN ('ADD', 'CONSUME', 'DISCARD', 'ADJUST')),
    qty_delta  NUMERIC(12, 3) NOT NULL,
    reason     VARCHAR(200),
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX pantry_event_lot_idx ON pantry_event (lot_id);
