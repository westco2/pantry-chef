package dev.seomyeongin.pantry.pantry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.Fixtures;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 사용 · 버림 · 요리 되돌리기 (24시간 안, 한 번만, 같은 가구). */
class CancelApiTest extends IntegrationTest {

    @Autowired JdbcClient jdbc;
    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;

    private Login me;
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
    }

    private long lastEventId(long lotId, String type) {
        return jdbc.sql("SELECT max(id) FROM pantry_event WHERE lot_id = :l AND type = :t")
                .param("l", lotId).param("t", type).query(Long.class).single();
    }

    private void backdate(String table, String column, long id, int hours) {
        jdbc.sql("UPDATE " + table + " SET " + column + " = now() - make_interval(hours => :h) WHERE id = :id")
                .param("h", hours).param("id", id).update();
    }

    private double totalOf(String ingredient) throws Exception {
        List<Number> t = JsonPath.read(body(getAs(me, "/api/pantry")), "$[?(@.ingredientName=='" + ingredient + "')].totalQty");
        return t.isEmpty() ? 0 : t.get(0).doubleValue();
    }

    @Test
    void 사용을_취소하면_수량과_상태가_돌아온다() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":300,"unit":"g"}""").andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT status FROM pantry_lot WHERE id = :l").param("l", lot).query(String.class).single())
                .isEqualTo("USED_UP");

        postJson(me, "/api/pantry/events/" + lastEventId(lot, "CONSUME") + "/cancel", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qtyRemaining").value(300))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(totalOf("닭고기")).isEqualTo(300);
        assertThat(jdbc.sql("SELECT closed_at FROM pantry_lot WHERE id = :l").param("l", lot).query(java.sql.Timestamp.class)
                .optional()).isEmpty();
    }

    @Test
    void 버림을_취소하면_통계에서_빠진다() throws Exception {
        long lot = addLot(me, ingredientId(me, "계란"), "10", "개", null);
        postJson(me, "/api/pantry/lots/" + lot + "/discard", """
                {"qty":4,"unit":"개","reason":"깨짐"}""");
        getAs(me, "/api/stats").andExpect(jsonPath("$.pantry.discarded[0].qty").value(4));

        postJson(me, "/api/pantry/events/" + lastEventId(lot, "DISCARD") + "/cancel", "{}").andExpect(status().isOk());
        getAs(me, "/api/stats").andExpect(jsonPath("$.pantry.discarded").isEmpty());
        assertThat(totalOf("계란")).isEqualTo(10);
    }

    @Test
    void 전부_버린_것을_취소하면_다시_ACTIVE가_되어_버린_묶음_수에서_빠진다() throws Exception {
        long lot = addLot(me, ingredientId(me, "계란"), "10", "개", null);
        postJson(me, "/api/pantry/lots/" + lot + "/discard", "{}");
        getAs(me, "/api/stats").andExpect(jsonPath("$.pantry.lotsDiscarded").value(1));
        postJson(me, "/api/pantry/events/" + lastEventId(lot, "DISCARD") + "/cancel", "{}").andExpect(status().isOk());
        getAs(me, "/api/stats").andExpect(jsonPath("$.pantry.lotsDiscarded").value(0));
    }

    @Test
    void 요리를_취소하면_모든_묶음이_돌아오고_요리_횟수에서_빠진다() throws Exception {
        long pork = ingredientId(me, "돼지고기");
        addLot(me, pork, "150", "g", today.plusDays(1).toString());
        addLot(me, pork, "500", "g", today.plusDays(5).toString());
        long cookLogId = cookJeyuk();
        assertThat(totalOf("돼지고기")).isEqualTo(450);
        getAs(me, "/api/stats").andExpect(jsonPath("$.cooking.cooks").value(1));

        postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isOk());
        assertThat(totalOf("돼지고기")).isEqualTo(650);
        getAs(me, "/api/pantry").andExpect(jsonPath("$[?(@.ingredientName=='돼지고기')].lots.length()").value(2));
        getAs(me, "/api/stats").andExpect(jsonPath("$.cooking.cooks").value(0))
                .andExpect(jsonPath("$.cooking.top").isEmpty());
        assertThat(jdbc.sql("SELECT count(*) FROM pantry_event WHERE cook_log_id = :c AND canceled_at IS NULL")
                .param("c", cookLogId).query(Integer.class).single()).isZero();
        // 두 번째 취소
        postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CANCELED"));
    }

    private long cookJeyuk() throws Exception {
        llm.willReturn(Fixtures.recipeJson("제육볶음", "돼지고기:200:g"));
        long jobId = longAt(postJson(me, "/api/recipes/lookup", """
                {"dishName":"%s"}""".formatted(Fixtures.unique("제육"))), "$.jobId");
        worker.drain();
        long recipeId = longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");
        return longAt(postJson(me, "/api/recipes/" + recipeId + "/cook", "{}").andExpect(status().isOk()), "$.cookLogId");
    }

    @Test
    void 사용이_24시간_지나면_취소할_수_없다() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""");
        long event = lastEventId(lot, "CONSUME");
        backdate("pantry_event", "created_at", event, 25);
        postJson(me, "/api/pantry/events/" + event + "/cancel", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANCEL_EXPIRED"));
        assertThat(totalOf("닭고기")).isEqualTo(200);
    }

    @Test
    void 요리도_24시간이_지나면_취소할_수_없다() throws Exception {
        addLot(me, ingredientId(me, "돼지고기"), "500", "g", null);
        long cookLogId = cookJeyuk();
        backdate("cook_log", "cooked_at", cookLogId, 25);
        postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANCEL_EXPIRED"));
        assertThat(totalOf("돼지고기")).isEqualTo(300);
    }

    @Test
    void 두_번_취소하면_409() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""");
        long event = lastEventId(lot, "CONSUME");
        postJson(me, "/api/pantry/events/" + event + "/cancel", "{}").andExpect(status().isOk());
        postJson(me, "/api/pantry/events/" + event + "/cancel", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CANCELED"));
        assertThat(totalOf("닭고기")).isEqualTo(300);
    }

    @Test
    void 다른_가구의_기록은_404() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""");
        long event = lastEventId(lot, "CONSUME");
        Login other = signupAndLogin("남");
        createHousehold(other, "다른집");
        postJson(other, "/api/pantry/events/" + event + "/cancel", "{}").andExpect(status().isNotFound());
        postJson(other, "/api/cook-logs/999999/cancel", "{}").andExpect(status().isNotFound());
        assertThat(totalOf("닭고기")).isEqualTo(200);
    }

    @Test
    void 추가와_보정은_취소할_수_없고_요리에서_나온_사용은_개별_취소_못_한다() throws Exception {
        long lot = addLot(me, ingredientId(me, "돼지고기"), "500", "g", null);
        long addEvent = lastEventId(lot, "ADD");
        postJson(me, "/api/pantry/events/" + addEvent + "/cancel", "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANCEL_NOT_ALLOWED"));

        cookJeyuk();
        postJson(me, "/api/pantry/events/" + lastEventId(lot, "CONSUME") + "/cancel", "{}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("USE_COOK_CANCEL"));
        assertThat(totalOf("돼지고기")).isEqualTo(300);
    }

    @Test
    void 최근_기록은_요리를_한_줄로_묶고_취소_가능_여부를_알려준다() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""");
        postJson(me, "/api/pantry/lots/" + lot + "/discard", """
                {"qty":50,"unit":"g","reason":"상했어요"}""");
        long old = lastEventId(lot, "CONSUME");
        backdate("pantry_event", "created_at", old, 30);
        addLot(me, ingredientId(me, "돼지고기"), "500", "g", null);
        cookJeyuk();

        String res = body(getAs(me, "/api/pantry/history").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3)));   // 요리 1 + 버림 1 + 사용 1 (요리의 사용은 따로 안 나옴)
        assertThat(JsonPath.<List<String>>read(res, "$[*].kind")).containsExactly("COOK", "DISCARD", "CONSUME");
        assertThat(JsonPath.<String>read(res, "$[0].ingredientName")).isNull();
        assertThat(JsonPath.<String>read(res, "$[0].recipeName")).isNotBlank();
        assertThat(JsonPath.<String>read(res, "$[0].userName")).isEqualTo("명인");
        assertThat(JsonPath.<Boolean>read(res, "$[0].cancelable")).isTrue();
        assertThat(JsonPath.<String>read(res, "$[1].ingredientName")).isEqualTo("닭고기");
        assertThat(JsonPath.<Number>read(res, "$[1].qty").intValue()).isEqualTo(50);
        assertThat(JsonPath.<String>read(res, "$[1].unit")).isEqualTo("g");
        assertThat(JsonPath.<String>read(res, "$[1].reason")).isEqualTo("상했어요");
        assertThat(JsonPath.<Boolean>read(res, "$[2].cancelable")).isFalse(); // 30시간 전

        long discard = ((Number) JsonPath.read(res, "$[1].id")).longValue();
        postJson(me, "/api/pantry/events/" + discard + "/cancel", "{}").andExpect(status().isOk());
        getAs(me, "/api/pantry/history?limit=1").andExpect(jsonPath("$.length()").value(1));
        String after = body(getAs(me, "/api/pantry/history"));
        assertThat(JsonPath.<String>read(after, "$[1].canceledAt")).isNotNull();
        assertThat(JsonPath.<Boolean>read(after, "$[1].cancelable")).isFalse();
        // 다른 가구에는 보이지 않는다
        Login other = signupAndLogin("남");
        createHousehold(other, "다른집");
        getAs(other, "/api/pantry/history").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 같은_기록을_동시에_취소하면_하나만_성공하고_수량은_한_번만_돌아온다() throws Exception {
        long lot = addLot(me, ingredientId(me, "닭고기"), "300", "g", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""");
        long event = lastEventId(lot, "CONSUME");

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson(me, "/api/pantry/events/" + event + "/cancel", "{}").andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(threads - 1);
        assertThat(totalOf("닭고기")).isEqualTo(300); // 200이 아니라 300 → 한 번만 돌아옴
    }

    @Test
    void 다른_가구의_실제_요리_기록은_취소할_수_없다() throws Exception {
        addLot(me, ingredientId(me, "돼지고기"), "500", "g", null);
        long cookLogId = cookJeyuk();
        Login other = signupAndLogin("남");
        createHousehold(other, "다른집");
        postJson(other, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isNotFound());
        assertThat(totalOf("돼지고기")).isEqualTo(300);
        assertThat(jdbc.sql("SELECT canceled_at FROM cook_log WHERE id = :c").param("c", cookLogId)
                .query(java.sql.Timestamp.class).optional()).isEmpty();
    }

    /**
     * 한 묶음의 version 충돌을 DB 트리거로 만든다: 그 묶음의 UPDATE를 건너뛰면 JPA가 영향 행 0개를 보고
     * 낙관적 락 충돌(409 CONCURRENT_UPDATE)로 처리한다. 앞 묶음은 이미 되돌려졌더라도 전체가 롤백돼야 한다.
     */
    @Test
    void 요리_취소_중_한_묶음이_충돌하면_전부_롤백된다() throws Exception {
        long pork = ingredientId(me, "돼지고기");
        addLot(me, pork, "150", "g", today.plusDays(1).toString());
        long second = addLot(me, pork, "500", "g", today.plusDays(5).toString());
        long cookLogId = cookJeyuk(); // 150 + 50
        assertThat(totalOf("돼지고기")).isEqualTo(450);

        jdbc.sql("CREATE OR REPLACE FUNCTION skip_lot_update() RETURNS trigger AS $$ BEGIN RETURN NULL; END $$ LANGUAGE plpgsql").update();
        jdbc.sql("CREATE TRIGGER skip_lot_update_t BEFORE UPDATE ON pantry_lot FOR EACH ROW WHEN (OLD.id = " + second
                + ") EXECUTE FUNCTION skip_lot_update()").update();
        try {
            postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
        } finally {
            jdbc.sql("DROP TRIGGER skip_lot_update_t ON pantry_lot").update();
        }
        assertThat(totalOf("돼지고기")).isEqualTo(450); // 먼저 되돌려진 묶음도 그대로
        assertThat(jdbc.sql("SELECT canceled_at FROM cook_log WHERE id = :c").param("c", cookLogId)
                .query(java.sql.Timestamp.class).optional()).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM pantry_event WHERE cook_log_id = :c AND canceled_at IS NOT NULL")
                .param("c", cookLogId).query(Integer.class).single()).isZero();

        // 충돌이 사라지면 다시 취소할 수 있다
        postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andExpect(status().isOk());
        assertThat(totalOf("돼지고기")).isEqualTo(650);
    }

    @Test
    void 같은_요리를_동시에_취소하면_하나만_성공하고_수량은_한_번만_돌아온다() throws Exception {
        long pork = ingredientId(me, "돼지고기");
        addLot(me, pork, "150", "g", today.plusDays(1).toString());
        addLot(me, pork, "500", "g", today.plusDays(5).toString());
        long cookLogId = cookJeyuk();

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson(me, "/api/cook-logs/" + cookLogId + "/cancel", "{}").andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(threads - 1);
        assertThat(totalOf("돼지고기")).isEqualTo(650); // 한 번만 돌아옴
    }
}
