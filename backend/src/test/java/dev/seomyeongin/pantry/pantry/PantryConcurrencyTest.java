package dev.seomyeongin.pantry.pantry;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.pantry.PantryDtos.AddLotRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.ConsumeRequest;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;

/** 두 사람이 같은 묶음을 동시에 써도 수량이 꼬이지 않는다 (사라진 업데이트가 없다). */
class PantryConcurrencyTest extends IntegrationTest {

    @Autowired PantryService pantry;
    @Autowired PantryLotRepository lots;
    @Autowired PantryEventRepository events;

    @Test
    void 동시에_써도_남은_양은_성공한_사용만큼만_줄어든다() throws Exception {
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        long householdId = ((Number) JsonPath.read(
                getAs(me, "/api/households/me").andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        long eggId = ((Number) JsonPath.read(
                getAs(me, "/api/ingredients?q=계란").andReturn().getResponse().getContentAsString(), "$[0].id"))
                .longValue();

        int threads = 8;
        long lotId = pantry.addLot(me.userId(), householdId, new AddLotRequest(eggId, BigDecimal.valueOf(threads),
                Unit.EA, LocalDate.of(2026, 11, 1), null)).id();

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    pantry.consume(me.userId(), householdId, lotId, new ConsumeRequest(BigDecimal.ONE, Unit.EA));
                    return true;
                } catch (OptimisticLockingFailureException conflict) {
                    return false; // 409로 응답되는 경우. 앱은 새로 불러와 다시 시도한다.
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> r : results) {
            if (r.get(30, TimeUnit.SECONDS)) succeeded++;
        }
        pool.shutdown();
        System.out.printf("[concurrency] %d threads: %d succeeded, %d conflicted (409)%n",
                threads, succeeded, threads - succeeded);

        BigDecimal remaining = lots.findById(lotId).orElseThrow().getQtyRemaining();
        long consumeEvents = events.findByLotIdOrderById(lotId).stream()
                .filter(e -> e.getType() == PantryEvent.Type.CONSUME).count();

        assertThat(succeeded).isPositive();
        assertThat(remaining).isEqualByComparingTo(BigDecimal.valueOf(threads - succeeded));
        assertThat(consumeEvents).isEqualTo(succeeded);
    }
}
