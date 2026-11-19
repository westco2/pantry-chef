package dev.seomyeongin.pantry.ai;

import java.util.List;
import java.util.Map;

/**
 * 언어 모델 호출은 모두 여기를 거친다. 작업 코드는 Ollama를 모른다.
 * 테스트에서는 가짜 구현으로 바꿔 끼운다.
 */
public interface LlmClient {

    /** 설치된 모델과 이미지 입력 가능 여부. */
    List<ModelInfo> listModels();

    /** 한 번 호출. 실패하면 {@link LlmException}. */
    LlmResponse chat(LlmRequest request);

    /** 모델을 메모리에 미리 올린다 (첫 요청의 로딩 시간을 없애기 위해). @return 걸린 시간(ms) */
    long warmUp(String model);

    record ModelInfo(String name, boolean supportsVision) {}

    /**
     * @param jsonSchema 출력 형식(JSON Schema). 모델은 이 형식으로만 답한다.
     * @param images     이미지 원본 바이트 (없으면 빈 목록)
     */
    record LlmRequest(String model, String system, String prompt, List<byte[]> images,
                      Map<String, Object> jsonSchema) {}

    /**
     * @param content   모델 출력 (JSON 문자열)
     * @param loadMs    모델을 메모리에 올리는 데 걸린 시간
     * @param processMs 로딩을 뺀 처리 시간 (모델 비교에 쓴다)
     */
    record LlmResponse(String content, long loadMs, long processMs) {}

    /** retryable=false면 다시 해도 소용없다 (예: 모델이 없음). */
    class LlmException extends RuntimeException {
        private final boolean retryable;

        public LlmException(String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
