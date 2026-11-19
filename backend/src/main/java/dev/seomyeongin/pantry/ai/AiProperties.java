package dev.seomyeongin.pantry.ai;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * pantry.ai.* 설정.
 *
 * @param ollamaUrl    Ollama 주소
 * @param defaultModel 가구 설정도 요청 지정도 없을 때 쓰는 모델
 * @param timeout      모델 한 번 호출의 최대 시간 (첫 로딩 포함)
 * @param maxAttempts  일시적 오류 · 형식 오류일 때 작업을 몇 번까지 시도할지
 */
@ConfigurationProperties("pantry.ai")
public record AiProperties(String ollamaUrl, String defaultModel, Duration timeout, int maxAttempts) {
    public AiProperties {
        if (timeout == null) timeout = Duration.ofMinutes(3);
        if (maxAttempts <= 0) maxAttempts = 2;
    }
}
