package dev.seomyeongin.pantry.job;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/**
 * 워커 스레드를 concurrency개 띄운다. 각 스레드는 큐에서 하나 가져가 처리하고, 비어 있으면 잠시 쉰다.
 * 같은 작업을 두 스레드가 가져가지 않는 건 큐(FOR UPDATE SKIP LOCKED)가 보장한다.
 * 동시에 몇 개를 돌릴지는 Ollama의 OLLAMA_NUM_PARALLEL과 맞춘다 (모델 하나를 여러 요청이 나눠 씀).
 * 테스트에서는 끄고 {@link AiJobWorker#drain()}을 직접 부른다.
 */
@Configuration
@ConditionalOnProperty(name = "pantry.ai.worker.enabled", havingValue = "true", matchIfMissing = true)
public class AiWorkerScheduler {

    private static final Logger log = LoggerFactory.getLogger(AiWorkerScheduler.class);

    private final AiJobWorker worker;
    private final AiJobQueue queue;
    private final int concurrency;
    private final Duration pollInterval;
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running = true;

    public AiWorkerScheduler(AiJobWorker worker, AiJobQueue queue,
                             @Value("${pantry.ai.worker.concurrency:2}") int concurrency,
                             @Value("${pantry.ai.worker.poll-interval:1s}") Duration pollInterval) {
        this.worker = worker;
        this.queue = queue;
        this.concurrency = Math.max(1, concurrency);
        this.pollInterval = pollInterval;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        int requeued = queue.requeueInterrupted(); // 워커를 띄우기 전에 (모두 이 서버 한 대의 워커)
        if (requeued > 0) log.info("중단됐던 AI 작업 {}건을 다시 큐에 넣음", requeued);
        for (int i = 1; i <= concurrency; i++) {
            Thread t = new Thread(this::loop, "ai-worker-" + i);
            t.setDaemon(true);
            t.start();
            threads.add(t);
        }
        log.info("AI 워커 {}개 시작", concurrency);
    }

    private void loop() {
        while (running) {
            try {
                if (!worker.runOnce()) Thread.sleep(pollInterval.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                log.error("AI 워커 오류", e); // DB가 잠깐 끊겨도 스레드는 살아 있게
                try {
                    Thread.sleep(pollInterval.toMillis());
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        threads.forEach(Thread::interrupt);
    }
}
