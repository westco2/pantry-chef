package dev.seomyeongin.pantry.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 서버가 뜰 때 기본 모델을 미리 올려 둔다. 모델 로딩(실측 약 9초)이 첫 영수증의 대기 시간에 더해지지 않게 한다.
 * 수십 초 걸릴 수 있으므로 서버 시작을 막지 않도록 따로 돌리고, 실패해도 앱은 그대로 뜬다.
 */
@Component
public class ModelWarmer {

    private static final Logger log = LoggerFactory.getLogger(ModelWarmer.class);

    private final LlmClient llm;
    private final AiProperties props;

    public ModelWarmer(LlmClient llm, AiProperties props) {
        this.llm = llm;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmUpOnStartup() {
        if (!props.warmUp()) return;
        Thread t = new Thread(() -> {
            try {
                long ms = llm.warmUp(props.defaultModel());
                log.info("모델 {} 미리 올림 ({} ms, {} 동안 유지)", props.defaultModel(), ms, props.keepAlive());
            } catch (RuntimeException e) {
                log.warn("모델 미리 올리기 실패: {}", e.getMessage());
            }
        }, "model-warmup");
        t.setDaemon(true);
        t.start();
    }
}
