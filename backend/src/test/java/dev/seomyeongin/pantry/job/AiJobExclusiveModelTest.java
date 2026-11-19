package dev.seomyeongin.pantry.job;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 워커가 여럿일 때: 기본 모델(gemma4:26b) 작업끼리는 동시에, 다른 모델 작업은 혼자만.
 * 다른 모델이 같이 돌면 Ollama가 기본 모델을 메모리에서 내린다.
 */
class AiJobExclusiveModelTest extends IntegrationTest {

    @Autowired AiJobQueue queue;
    @Autowired AiJobWorker worker;
    @Autowired AiJobRepository jobs;
    @Autowired AiModelRepository models;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;

    private long householdId, userId, shared, other;

    @BeforeEach
    void setUp() throws Exception {
        worker.drain();
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        householdId = longAt(getAs(me, "/api/households/me"), "$.id");
        userId = me.userId();
        shared = models.findByName(FakeLlmClient.VISION_A).orElseThrow().getId(); // 시스템 기본 모델
        other = models.findByName(FakeLlmClient.VISION_B).orElseThrow().getId();
    }

    @Test
    void 다른_모델_작업은_아무것도_돌지_않을_때만_혼자_돈다() {
        long s1 = enqueue(shared), ex = enqueue(other), s2 = enqueue(shared);

        assertThat(queue.claimNext()).contains(s1);
        assertThat(queue.claimNext()).contains(s2);        // ex는 s1이 도는 중이라 건너뛰고 뒤의 s2
        assertThat(queue.claimNext()).isEmpty();           // ex는 둘 다 끝나야
        done(s1);
        assertThat(queue.claimNext()).isEmpty();
        done(s2);
        assertThat(queue.claimNext()).contains(ex);        // 이제 혼자

        long s3 = enqueue(shared);
        assertThat(queue.claimNext()).isEmpty();           // ex가 도는 동안은 아무것도
        done(ex);
        assertThat(queue.claimNext()).contains(s3);
        done(s3);
    }

    @Test
    void 워커_여럿이_동시에_가져가도_다른_모델_작업은_항상_혼자다() throws Exception {
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 24; i++) created.add(enqueue(i % 4 == 0 ? other : shared));

        int workers = 4;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<String> violations = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Integer> sharedOverlap = new ConcurrentLinkedQueue<>();
        List<Future<?>> futures = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            futures.add(pool.submit(() -> {
                start.await();
                int idle = 0;
                while (idle < 20) {
                    Optional<Long> id = queue.claimNext();
                    if (id.isEmpty() || !created.contains(id.get())) {
                        idle++;
                        Thread.sleep(10);
                        continue;
                    }
                    idle = 0;
                    var running = jdbc.sql("SELECT model_id FROM ai_job WHERE status = 'RUNNING' AND id = ANY(:ids)")
                            .param("ids", created.toArray(Long[]::new)).query(Long.class).list();
                    if (running.contains(other) && running.size() > 1) violations.add(running.toString());
                    if (!running.contains(other)) sharedOverlap.add(running.size());
                    Thread.sleep(30); // 처리하는 척
                    done(id.get());
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();

        long finished = jdbc.sql("SELECT count(*) FROM ai_job WHERE status = 'DONE' AND id = ANY(:ids)")
                .param("ids", created.toArray(Long[]::new)).query(Long.class).single();
        System.out.printf("[exclusive] 24 jobs, %d workers: done %d, violations %d, max shared overlap %d%n",
                workers, finished, violations.size(), sharedOverlap.stream().max(Integer::compare).orElse(0));
        assertThat(violations).isEmpty();
        assertThat(finished).isEqualTo(24);
        assertThat(sharedOverlap.stream().max(Integer::compare).orElse(0)).isGreaterThan(1); // 기본 모델끼리는 실제로 겹쳤다
    }

    private long enqueue(long modelId) {
        return tx.execute(s -> queue.enqueue(householdId, userId, AiJob.Type.RECEIPT_PARSE, modelId, "t",
                "{\"receiptId\":0}").getId());
    }

    private void done(long id) {
        queue.complete(id, "{}", 1);
    }
}
