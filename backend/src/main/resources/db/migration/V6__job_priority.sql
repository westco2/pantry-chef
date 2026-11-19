-- 사람이 화면에서 기다리는 작업(영수증 · 레시피)을 모델 비교 같은 뒷작업보다 먼저 처리한다.
-- 숫자가 작을수록 먼저. 같은 우선순위 안에서는 먼저 들어온 순서.
ALTER TABLE ai_job ADD COLUMN priority SMALLINT NOT NULL DEFAULT 0;
UPDATE ai_job SET priority = 1 WHERE type = 'RECOMMEND';
UPDATE ai_job SET priority = 9 WHERE type = 'RECEIPT_COMPARE';

DROP INDEX ai_job_queued_idx;
CREATE INDEX ai_job_queued_idx ON ai_job (priority, created_at, id) WHERE status = 'QUEUED';
