-- 사람별 알레르기 · 기피 재료. 한 재료는 한 사람에게 알레르기 또는 기피 중 하나다 (둘 다일 수 없다).
-- 재료 사전과 FK로 묶어 추천 · 레시피에서 재료 줄과 바로 조인한다.
CREATE TABLE user_ingredient_preference (
    user_id       BIGINT      NOT NULL REFERENCES app_user (id),
    ingredient_id BIGINT      NOT NULL REFERENCES ingredient (id),
    kind          VARCHAR(10) NOT NULL CHECK (kind IN ('ALLERGY', 'AVOID')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, ingredient_id)
);
CREATE INDEX user_ingredient_preference_ingredient_idx ON user_ingredient_preference (ingredient_id);
