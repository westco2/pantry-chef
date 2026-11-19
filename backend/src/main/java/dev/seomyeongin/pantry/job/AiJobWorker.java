package dev.seomyeongin.pantry.job;

import dev.seomyeongin.pantry.ai.LlmClient.LlmException;
import dev.seomyeongin.pantry.job.AiJobHandler.InvalidOutputException;
import dev.seomyeongin.pantry.job.AiJobHandler.Outcome;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 큐에서 작업을 하나씩 꺼내 처리한다. 언제 돌릴지는 {@link AiWorkerScheduler}가 정한다. */
@Component
public class AiJobWorker {

    private static final Logger log = LoggerFactory.getLogger(AiJobWorker.class);

    private final AiJobQueue queue;
    private final Map<AiJob.Type, AiJobHandler> handlers = new EnumMap<>(AiJob.Type.class);

    public AiJobWorker(AiJobQueue queue, List<AiJobHandler> handlers) {
        this.queue = queue;
        handlers.forEach(h -> this.handlers.put(h.type(), h));
    }

    /** 큐가 빌 때까지 처리한다. */
    public void drain() {
        while (runOnce()) {
            // 다음 작업
        }
    }

    /** @return 처리한 작업이 있었으면 true */
    public boolean runOnce() {
        Optional<Long> claimed = queue.claimNext();
        if (claimed.isEmpty()) return false;
        AiJob job = queue.get(claimed.get());
        AiJobHandler handler = handlers.get(job.getType());
        try {
            Outcome outcome = handler.handle(job);
            queue.complete(job.getId(), outcome.resultJson(), outcome.latencyMs());
        } catch (AiJobHandler.JobRejectedException e) {
            fail(job, handler, e.getMessage(), true, false);
        } catch (InvalidOutputException e) {
            fail(job, handler, "모델 출력 형식 오류: " + e.getMessage(), false, true);
        } catch (LlmException e) {
            fail(job, handler, e.getMessage(), null, e.retryable());
        } catch (RuntimeException e) {
            log.error("AI 작업 {} 처리 중 오류", job.getId(), e);
            fail(job, handler, "처리 중 오류: " + e.getClass().getSimpleName(), null, false);
        }
        return true;
    }

    private void fail(AiJob job, AiJobHandler handler, String error, Boolean outputValid, boolean retryable) {
        boolean requeued = queue.failOrRetry(job.getId(), error, outputValid, retryable);
        log.warn("AI 작업 {} 실패 (시도 {}, {}): {}", job.getId(), job.getAttempts(),
                requeued ? "다시 시도" : "중단", error);
        if (!requeued) handler.onFailed(job, error);
    }
}
