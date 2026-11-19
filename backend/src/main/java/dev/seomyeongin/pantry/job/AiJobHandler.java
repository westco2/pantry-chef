package dev.seomyeongin.pantry.job;

/**
 * 작업 종류별 처리. 모델 호출은 트랜잭션 밖에서 하고, 저장은 짧은 트랜잭션으로 나눈다.
 * 같은 작업이 다시 실행돼도 결과가 한 벌만 남아야 한다 (서버가 중간에 꺼지면 다시 돌기 때문).
 */
public interface AiJobHandler {

    AiJob.Type type();

    Outcome handle(AiJob job);

    /** 더 시도하지 않고 실패로 끝났을 때 (예: 영수증 상태를 FAILED로). */
    void onFailed(AiJob job, String error);

    /** @param resultJson 작업 결과 요약 (ai_job.result) */
    record Outcome(String resultJson, long latencyMs) {}

    /** 형식은 맞지만 처리할 수 없는 요청 (예: 요리 이름이 아님). 다시 해도 같으므로 바로 실패. */
    class JobRejectedException extends RuntimeException {
        public JobRejectedException(String message) {
            super(message);
        }
    }

    /** 모델이 약속한 형식으로 답하지 않음. 다시 시도할 수 있다. */
    class InvalidOutputException extends RuntimeException {
        public InvalidOutputException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
