-- Phase 4: 요리하기(재료 차감), 레시피 좋아요 · 싫어요, 추천 · 모델 비교 작업

CREATE TABLE cook_log (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    household_id BIGINT      NOT NULL REFERENCES household (id),
    user_id      BIGINT      NOT NULL REFERENCES app_user (id),
    recipe_id    BIGINT      NOT NULL REFERENCES recipe (id),
    servings     INT         NOT NULL CHECK (servings > 0),
    cooked_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX cook_log_household_idx ON cook_log (household_id, cooked_at DESC);

-- 요리하면서 쓴 양은 어느 요리 때문인지 남긴다.
ALTER TABLE pantry_event ADD COLUMN cook_log_id BIGINT REFERENCES cook_log (id);
-- 통계(기간별 버린 양)용
CREATE INDEX pantry_event_type_created_idx ON pantry_event (type, created_at);

CREATE TABLE recipe_feedback (
    user_id    BIGINT      NOT NULL REFERENCES app_user (id),
    recipe_id  BIGINT      NOT NULL REFERENCES recipe (id),
    rating     VARCHAR(10) NOT NULL CHECK (rating IN ('LIKE', 'DISLIKE')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, recipe_id)
);

ALTER TABLE ai_job DROP CONSTRAINT ai_job_type_check;
ALTER TABLE ai_job ADD CONSTRAINT ai_job_type_check
    CHECK (type IN ('RECEIPT_PARSE', 'RECIPE_LOOKUP', 'RECOMMEND', 'RECEIPT_COMPARE'));
