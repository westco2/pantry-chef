package dev.seomyeongin.pantry.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.pantry.PantryLotRepository;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 두 사람이 같은 영수증을 동시에 확정해도 냉장고에는 한 번만 들어간다. */
class ReceiptConfirmConcurrencyTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;
    @Autowired PantryLotRepository lots;

    @Test
    void 동시에_확정하면_한_명만_성공하고_묶음은_한_벌만_생긴다() throws Exception {
        llm.reset();
        worker.drain();
        Login me = signupAndLogin("명인");
        String code = createHousehold(me, "우리집");
        Login partner = signupAndLogin("짝꿍");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code)).andExpect(status().isOk());

        // 확정할 수 있는 영수증: 사전에 바로 연결되는 대파 한 줄
        llm.willReturn("""
                {"storeName":null,"purchasedAt":null,"totalAmount":null,"items":[
                 {"rawName":"대파","qty":1,"price":null,"isIngredient":true,"ingredientName":"대파","amountPerItem":null,"unit":null}]}""");
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        worker.drain();

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Login who = i % 2 == 0 ? me : partner;
            results.add(pool.submit(() -> {
                start.await();
                return postJson(who, "/api/receipts/" + receiptId + "/confirm", "")
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();

        System.out.println("[confirm-race] statuses " + statuses);
        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(threads - 1);
        long householdId = longAt(getAs(me, "/api/households/me"), "$.id");
        long fromReceipt = lots.findAll().stream().filter(l -> l.getHouseholdId().equals(householdId)).count();
        assertThat(fromReceipt).isEqualTo(1);
    }
}
