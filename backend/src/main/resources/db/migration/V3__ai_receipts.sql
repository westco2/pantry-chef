-- 2주차: AI 모델 · 작업 큐, 영수증과 품목

CREATE TABLE ai_model (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name           VARCHAR(100) NOT NULL UNIQUE,   -- Ollama 모델 이름 (예: gemma4:26b)
    display_name   VARCHAR(100) NOT NULL,
    supports_vision BOOLEAN     NOT NULL,
    enabled        BOOLEAN      NOT NULL,          -- Ollama에서 사라지면 false (기록은 남긴다)
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE household_ai_setting (
    household_id BIGINT      NOT NULL REFERENCES household (id),
    task         VARCHAR(20) NOT NULL CHECK (task IN ('RECEIPT_PARSE', 'RECIPE_GEN')),
    model_id     BIGINT      NOT NULL REFERENCES ai_model (id),
    PRIMARY KEY (household_id, task)
);

CREATE TABLE ai_job (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id   BIGINT      NOT NULL REFERENCES household (id),
    user_id        BIGINT      NOT NULL REFERENCES app_user (id),
    type           VARCHAR(20) NOT NULL CHECK (type IN ('RECEIPT_PARSE')),
    status         VARCHAR(10) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED')),
    model_id       BIGINT      NOT NULL REFERENCES ai_model (id),
    prompt_version VARCHAR(30) NOT NULL,
    payload        JSONB       NOT NULL,
    result         JSONB,
    error          VARCHAR(500),
    attempts       INT         NOT NULL DEFAULT 0,
    latency_ms     BIGINT,                         -- 모델 로딩 시간을 뺀 처리 시간
    output_valid   BOOLEAN,                        -- 출력이 JSON 스키마를 지켰는지
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at     TIMESTAMPTZ,
    finished_at    TIMESTAMPTZ
);
-- 워커는 QUEUED 중 가장 오래된 것을 가져간다.
CREATE INDEX ai_job_queued_idx ON ai_job (created_at, id) WHERE status = 'QUEUED';
CREATE INDEX ai_job_household_idx ON ai_job (household_id);

CREATE TABLE receipt (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id       BIGINT       NOT NULL REFERENCES household (id),
    created_by_user_id BIGINT       NOT NULL REFERENCES app_user (id),
    image_path         VARCHAR(300) NOT NULL,
    store_name         VARCHAR(100),
    purchased_at       DATE,
    total_amount       INT,
    status             VARCHAR(10)  NOT NULL CHECK (status IN ('UPLOADED', 'PARSING', 'PARSED', 'CONFIRMED', 'FAILED')),
    parser             VARCHAR(10)  CHECK (parser IN ('VISION')),
    model_id           BIGINT       REFERENCES ai_model (id),
    last_job_id        BIGINT       REFERENCES ai_job (id),
    parse_ms           BIGINT,
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    confirmed_at       TIMESTAMPTZ
);
CREATE INDEX receipt_household_idx ON receipt (household_id, created_at DESC);

CREATE TABLE receipt_line (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receipt_id       BIGINT       NOT NULL REFERENCES receipt (id) ON DELETE CASCADE,
    line_no          INT          NOT NULL,
    -- 원문 (사용자가 직접 추가한 줄은 비어 있다)
    raw_name         VARCHAR(200),
    raw_qty          NUMERIC(12, 3),
    raw_price        INT,
    -- AI 제안
    ai_is_ingredient BOOLEAN,
    ai_name          VARCHAR(80),                   -- AI가 정리한 재료 이름 (예: "국산 깐마늘 200g" → "깐마늘")
    ai_ingredient_id BIGINT       REFERENCES ingredient (id),
    ai_qty           NUMERIC(12, 3),
    ai_unit          VARCHAR(10),
    ai_expires_at    DATE,
    -- 사용자 최종값
    ingredient_id    BIGINT       REFERENCES ingredient (id),
    qty              NUMERIC(12, 3) CHECK (qty > 0),
    unit             VARCHAR(10),
    expires_at       DATE,
    excluded         BOOLEAN      NOT NULL DEFAULT false,
    user_added       BOOLEAN      NOT NULL DEFAULT false,
    edited           BOOLEAN,                       -- 확정 시 계산: AI 제안 ≠ 최종값
    UNIQUE (receipt_id, line_no)
);

ALTER TABLE pantry_lot ADD COLUMN receipt_line_id BIGINT REFERENCES receipt_line (id);
