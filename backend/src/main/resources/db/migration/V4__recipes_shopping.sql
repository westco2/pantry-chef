-- Phase 3: 레시피(요리 이름으로 찾기), 장보기 목록

-- 레시피는 재료 사전처럼 가구와 상관없이 함께 쓴다 (개인 정보가 없는 일반 레시피).
CREATE TABLE recipe (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            VARCHAR(100) NOT NULL,
    name_normalized VARCHAR(100) NOT NULL,          -- 공백 · 대소문자 무시 ("김치 찌개" = "김치찌개")
    servings        INT          NOT NULL CHECK (servings > 0),
    cook_time_min   INT          CHECK (cook_time_min > 0),
    difficulty      VARCHAR(10)  CHECK (difficulty IN ('쉬움', '보통', '어려움')),
    steps           JSONB        NOT NULL,          -- ["재료를 손질한다", ...]
    source          VARCHAR(10)  NOT NULL CHECK (source IN ('AI', 'USER')),
    model_id        BIGINT       REFERENCES ai_model (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- 같은 이름을 다시 찾으면 가장 최근 레시피를 쓴다.
CREATE INDEX recipe_name_idx ON recipe (name_normalized, created_at DESC);

CREATE TABLE recipe_ingredient (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipe_id     BIGINT         NOT NULL REFERENCES recipe (id) ON DELETE CASCADE,
    position      INT            NOT NULL,
    name          VARCHAR(80)    NOT NULL,          -- AI가 쓴 재료 이름
    ingredient_id BIGINT         REFERENCES ingredient (id),  -- 사전에 연결되지 않으면 NULL ("확인 필요")
    qty           NUMERIC(12, 3) CHECK (qty > 0),   -- "약간"이면 NULL
    unit          VARCHAR(10),                      -- g, kg, ml, l, 개, 큰술, 작은술, 컵, 약간
    optional      BOOLEAN        NOT NULL DEFAULT false,
    UNIQUE (recipe_id, position)
);
CREATE INDEX recipe_ingredient_recipe_idx ON recipe_ingredient (recipe_id);

CREATE TABLE shopping_item (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id       BIGINT         NOT NULL REFERENCES household (id),
    created_by_user_id BIGINT         NOT NULL REFERENCES app_user (id),
    name               VARCHAR(80)    NOT NULL,
    ingredient_id      BIGINT         REFERENCES ingredient (id),
    qty                NUMERIC(12, 3) CHECK (qty > 0),  -- 양을 모르면 NULL (이름만)
    unit               VARCHAR(10),
    source_recipe_id   BIGINT         REFERENCES recipe (id),
    checked            BOOLEAN        NOT NULL DEFAULT false,
    checked_at         TIMESTAMPTZ,
    version            BIGINT         NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX shopping_item_household_idx ON shopping_item (household_id, checked);

ALTER TABLE ai_job DROP CONSTRAINT ai_job_type_check;
ALTER TABLE ai_job ADD CONSTRAINT ai_job_type_check CHECK (type IN ('RECEIPT_PARSE', 'RECIPE_LOOKUP'));
