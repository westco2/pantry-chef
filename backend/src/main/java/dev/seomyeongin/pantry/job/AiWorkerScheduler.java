package dev.seomyeongin.pantry.job;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 워커를 주기적으로 깨운다. 스케줄러 스레드가 하나라 동시에 처리하는 작업은 1개
 * (맥미니 한 대에서 큰 모델을 돌리므로 동시에 여러 개를 돌리면 오히려 느려진다).
 * 테스트에서는 끄고 {@link AiJobWorker#drain()}을 직접 부른다.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "pantry.ai.worker.enabled", havingValue = "true", matchIfMissing = true)
public class AiWorkerScheduler {

    private final AiJobWorker worker;
    private final AiJobQueue queue;

    public AiWorkerScheduler(AiJobWorker worker, AiJobQueue queue) {
        this.worker = worker;
        this.queue = queue;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        queue.requeueInterrupted();
    }

    @Scheduled(fixedDelayString = "${pantry.ai.worker.poll-interval:1s}")
    public void poll() {
        worker.drain();
    }
}
