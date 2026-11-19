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
 * @param keepAlive    마지막 호출 뒤 모델을 메모리에 남겨 둘 시간. Ollama 기본(5분)이면 저녁에 띄엄띄엄 쓸 때마다
 *                     모델을 다시 올리느라 첫 요청이 9초쯤 더 걸린다. 대신 그동안 메모리(모델당 약 18GB)를 차지한다.
 * @param warmUp       서버가 뜰 때 기본 모델을 미리 올려 둘지
 * @param numCtx       요청마다 쓰는 컨텍스트 크기(토큰). 0이면 Ollama 서버 기본값.
 *                     모델 기본값(gemma4는 262,144)이면 작업 메모리를 크게 예약해 다른 모델을 내린다.
 *                     같은 Ollama를 쓰는 다른 앱과 값이 다르면 요청마다 모델을 다시 올리므로
 *                     서버의 OLLAMA_CONTEXT_LENGTH와 맞춘다 (이 맥미니: 32,768).
 */
@ConfigurationProperties("pantry.ai")
public record AiProperties(String ollamaUrl, String defaultModel, Duration timeout, int maxAttempts,
                           Duration keepAlive, Boolean warmUp, Integer numCtx) {
    public AiProperties {
        if (timeout == null) timeout = Duration.ofMinutes(3);
        if (maxAttempts <= 0) maxAttempts = 2;
        if (keepAlive == null) keepAlive = Duration.ofMinutes(30);
        if (warmUp == null) warmUp = true;
        if (numCtx == null) numCtx = 32768;
    }

    /** Ollama keep_alive 형식 ("1800s"). */
    public String keepAliveParam() {
        return keepAlive.toSeconds() + "s";
    }
}
