package dev.seomyeongin.pantry.job;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 워커 여러 개가 동시에 큐를 비워도 같은 작업을 두 번 가져가지 않고, 빠뜨리지도 않는다.
 * 중복 방지는 "고르기 + 바꾸기"를 한 UPDATE 문으로 한 덕분이고, SKIP LOCKED는 다른 워커가
 * 잡고 있는 줄을 기다리지 않게 해 준다 (두 번째 테스트).
 */
class AiJobQueueConcurrencyTest extends IntegrationTest {

    @Autowired AiJobQueue queue;
    @Autowired AiJobWorker worker;
    @Autowired AiJobRepository jobs;
    @Autowired AiModelRepository models;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcClient jdbc;

    @Test
    void SKIP_LOCKED로_작업마다_정확히_한_워커만_가져간다() throws Exception {
        worker.drain();
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        long householdId = longAt(getAs(me, "/api/households/me"), "$.id");
        long modelId = models.findByName(FakeLlmClient.VISION_A).orElseThrow().getId();

        int jobCount = 40;
        Set<Long> created = new HashSet<>();
        tx.executeWithoutResult(s -> {
            for (int i = 0; i < jobCount; i++) {
                created.add(queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_PARSE, modelId, "test",
                        "{\"receiptId\":0}").getId());
            }
        });

        int workers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<Long> claimed = new ConcurrentLinkedQueue<>();
        List<Future<Integer>> results = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
            results.add(pool.submit(() -> {
                start.await();
                int mine = 0;
                for (Optional<Long> id; (id = queue.claimNext()).isPresent(); ) {
                    claimed.add(id.get());
                    mine++;
                }
                return mine;
            }));
        }
        start.countDown();
        List<Integer> perWorker = new ArrayList<>();
        for (Future<Integer> f : results) perWorker.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(claimed).hasSize(jobCount);
        assertThat(new HashSet<>(claimed)).isEqualTo(created);
        assertThat(jobs.findAllById(created)).allSatisfy(j -> {
            assertThat(j.getStatus()).isEqualTo(AiJob.Status.RUNNING);
            assertThat(j.getAttempts()).isEqualTo(1);
        });
        long busyWorkers = perWorker.stream().filter(n -> n > 0).count();
        System.out.printf("[skip-locked] %d workers, %d jobs: claimed %d, duplicates 0, per worker %s%n",
                workers, jobCount, claimed.size(), perWorker);
        assertThat(busyWorkers).isGreaterThan(1); // 실제로 여러 워커가 나눠 가졌다

        cleanup(created);
    }

    @Test
    void 다른_워커가_잡고_있는_작업은_기다리지_않고_다음_작업을_가져간다() throws Exception {
        worker.drain();
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        long householdId = longAt(getAs(me, "/api/households/me"), "$.id");
        long modelId = models.findByName(FakeLlmClient.VISION_A).orElseThrow().getId();
        List<Long> ids = tx.execute(s -> List.of(
                queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_PARSE, modelId, "test", "{\"receiptId\":0}").getId(),
                queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_PARSE, modelId, "test", "{\"receiptId\":0}").getId()));
        long oldest = ids.get(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        // 느린 워커: 가장 오래된 작업의 줄을 잠근 채 커밋하지 않는다
        Future<?> slow = pool.submit(() -> tx.executeWithoutResult(s -> {
            jdbc.sql("SELECT id FROM ai_job WHERE id = :id FOR UPDATE").param("id", oldest).query(Long.class).single();
            locked.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            Optional<Long> got = pool.submit(queue::claimNext).get(3, TimeUnit.SECONDS); // 기다리면 시간 초과
            assertThat(got).contains(ids.get(1));
        } finally {
            release.countDown();
            slow.get(10, TimeUnit.SECONDS);
            pool.shutdown();
        }
        cleanup(ids);
    }

    /** 다른 테스트의 drain이 가져가지 않게 끝낸다. */
    private void cleanup(java.util.Collection<Long> ids) {
        tx.executeWithoutResult(s -> jobs.findAllById(ids)
                .forEach(j -> j.failOrRetry("test cleanup", null, false, 1, j.getCreatedAt())));
    }
}
