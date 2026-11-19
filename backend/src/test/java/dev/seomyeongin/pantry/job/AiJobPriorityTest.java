package dev.seomyeongin.pantry.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** 사람이 기다리는 작업이 뒷작업(모델 비교)보다 먼저. 기다리는 동안 앞에 몇 건이 있는지 알려 준다. */
class AiJobPriorityTest extends IntegrationTest {

    @Autowired AiJobQueue queue;
    @Autowired AiJobWorker worker;
    @Autowired AiJobRepository jobs;
    @Autowired AiModelRepository models;
    @Autowired FakeLlmClient llm;
    @Autowired TransactionTemplate tx;

    @Test
    void 모델_비교가_먼저_들어와도_영수증_읽기가_먼저_처리된다() throws Exception {
        worker.drain();
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        long householdId = longAt(getAs(me, "/api/households/me"), "$.id");
        long model = models.findByName(FakeLlmClient.VISION_A).orElseThrow().getId();

        List<Long> ids = tx.execute(s -> List.of(
                queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_COMPARE, model, "t", "{\"receiptId\":0}").getId(),
                queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_COMPARE, model, "t", "{\"receiptId\":0}").getId(),
                queue.enqueue(householdId, me.userId(), AiJob.Type.RECEIPT_PARSE, model, "t", "{\"receiptId\":0}").getId()));
        long compare1 = ids.get(0), compare2 = ids.get(1), receipt = ids.get(2);

        // 늦게 들어온 영수증이 맨 앞, 두 번째 비교 앞에는 영수증과 첫 번째 비교
        getAs(me, "/api/jobs/" + receipt)
                .andExpect(jsonPath("$.ahead").value(0))
                .andExpect(jsonPath("$.estimatedWaitMs").value(0));
        getAs(me, "/api/jobs/" + compare2)
                .andExpect(jsonPath("$.ahead").value(2))
                .andExpect(jsonPath("$.estimatedRunMs").isNumber());
        long wait = longAt(getAs(me, "/api/jobs/" + compare2), "$.estimatedWaitMs");
        assertThat(wait).isPositive();

        assertThat(queue.claimNext()).contains(receipt);
        assertThat(queue.claimNext()).contains(compare1);
        // 영수증이 처리 중이면 그만큼 기다린다고 본다
        getAs(me, "/api/jobs/" + compare2).andExpect(jsonPath("$.ahead").value(2));
        assertThat(queue.claimNext()).contains(compare2);
        getAs(me, "/api/jobs/" + compare2).andExpect(jsonPath("$.ahead").value(0)); // 처리 중

        tx.executeWithoutResult(s -> jobs.findAllById(ids)
                .forEach(j -> j.failOrRetry("test cleanup", null, false, 1, j.getCreatedAt())));
    }

    @Test
    void 서버가_뜰_때_기본_모델을_미리_올린다() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (llm.warmedUp().isEmpty() && System.nanoTime() < deadline) Thread.sleep(50);
        assertThat(llm.warmedUp()).contains(FakeLlmClient.VISION_A);
    }
}
