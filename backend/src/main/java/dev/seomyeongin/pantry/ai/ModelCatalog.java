package dev.seomyeongin.pantry.ai;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** ai_model 테이블을 Ollama에 실제로 설치된 모델과 맞춘다. */
@Service
public class ModelCatalog {

    private static final Logger log = LoggerFactory.getLogger(ModelCatalog.class);

    private final LlmClient llm;
    private final AiModelRepository models;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ModelCatalog(LlmClient llm, AiModelRepository models, TransactionTemplate tx, Clock clock) {
        this.llm = llm;
        this.models = models;
        this.tx = tx;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void syncOnStartup() {
        try {
            sync();
        } catch (LlmClient.LlmException e) {
            // Ollama가 꺼져 있어도 앱은 뜬다. 모델 상태는 마지막으로 알던 값을 유지한다.
            log.warn("모델 목록을 가져오지 못함: {}", e.getMessage());
        }
    }

    /**
     * 트랜잭션을 @Transactional이 아니라 직접 연다. syncOnStartup()이 같은 객체의 sync()를 부르면
     * 스프링 프록시를 거치지 않아 @Transactional이 무시되고, 기존 모델의 변경이 저장되지 않았다.
     * Ollama 호출은 트랜잭션 밖에서 한다.
     */
    public void sync() {
        Map<String, LlmClient.ModelInfo> installed = new HashMap<>();
        for (LlmClient.ModelInfo m : llm.listModels()) installed.put(m.name(), m);
        tx.executeWithoutResult(s -> apply(installed));
    }

    private void apply(Map<String, LlmClient.ModelInfo> installed) {
        List<AiModel> known = models.findAll();
        for (AiModel model : known) {
            LlmClient.ModelInfo info = installed.remove(model.getName());
            if (info == null) model.syncWith(model.isSupportsVision(), false);
            else model.syncWith(info.supportsVision(), true);
        }
        for (LlmClient.ModelInfo info : installed.values()) {
            models.save(new AiModel(info.name(), info.name(), info.supportsVision(), clock.instant()));
        }
        log.info("AI 모델 {}개 사용 가능", models.findAll().stream().filter(AiModel::isEnabled).count());
    }
}
