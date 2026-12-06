-- 되돌리기: 잘못 누른 사용 · 버리기 · 요리하기를 24시간 안에 취소한다.
-- 기록은 지우지 않고 '취소됨'으로 표시한다 (통계는 취소되지 않은 것만 센다).
ALTER TABLE pantry_event
    ADD COLUMN canceled_at         TIMESTAMPTZ,
    ADD COLUMN canceled_by_user_id BIGINT REFERENCES app_user (id);

ALTER TABLE cook_log
    ADD COLUMN canceled_at         TIMESTAMPTZ,
    ADD COLUMN canceled_by_user_id BIGINT REFERENCES app_user (id);
