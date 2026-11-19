package dev.seomyeongin.pantry.cook;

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

class CookApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;
    @Autowired JdbcClient jdbc;

    private Login me;
    private long pork, onion, soonLot, laterLot;
    private long recipeId;
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        pork = ingredientId(me, "돼지고기");
        onion = ingredientId(me, "양파");
        soonLot = addLot(me, pork, "150", "g", today.plusDays(1).toString());
        laterLot = addLot(me, pork, "500", "g", today.plusDays(5).toString());
        addLot(me, onion, "1", "개", null);
        // 돼지고기 200g, 대파 1개(없음), 사전에 없는 가루(약간), 양파(없어도 됨)
        llm.willReturn(Fixtures.recipeJson("제육볶음", "돼지고기:200:g", "대파:1:개",
                Fixtures.unique("비밀가루") + "::약간", "양파:1:개:optional"));
        long jobId = longAt(postJson(me, "/api/recipes/lookup", """
                {"dishName":"%s"}""".formatted(Fixtures.unique("제육"))), "$.jobId");
        worker.drain();
        recipeId = longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");
    }

    @Test
    void 미리보기는_유통기한이_가까운_묶음부터_빼는_계획을_보여준다() throws Exception {
        getAs(me, "/api/recipes/" + recipeId + "/cook-preview")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].kind").value("DEDUCT"))
                .andExpect(jsonPath("$.steps[0].unit").value("g"))
                .andExpect(jsonPath("$.steps[0].takes[0].lotId").value(soonLot))
                .andExpect(jsonPath("$.steps[0].takes[0].amount").value(150))
                .andExpect(jsonPath("$.steps[0].takes[0].usesUp").value(true))
                .andExpect(jsonPath("$.steps[0].takes[1].lotId").value(laterLot))
                .andExpect(jsonPath("$.steps[0].takes[1].amount").value(50))
                .andExpect(jsonPath("$.steps[1].shortage").value(1))           // 대파 없음
                .andExpect(jsonPath("$.steps[2].kind").value("UNKNOWN"))
                .andExpect(jsonPath("$.steps[3].takes[0].amount").value(1));    // 양파

        // 미리 보기는 냉장고를 바꾸지 않는다
        getAs(me, "/api/pantry").andExpect(jsonPath("$[?(@.ingredientName=='돼지고기')].totalQty").value(650));
    }

    @Test
    void 요리하면_미리보기와_같은_양을_빼고_요리_기록에_이어진다() throws Exception {
        String preview = body(getAs(me, "/api/recipes/" + recipeId + "/cook-preview?servings=2"));
        long onionRow = ((Number) JsonPath.read(preview, "$.steps[3].rowId")).longValue();
        String previewSkip = body(getAs(me, "/api/recipes/" + recipeId + "/cook-preview?skip=" + onionRow));

        String result = body(postJson(me, "/api/recipes/" + recipeId + "/cook", """
                {"servings":2,"skipRowIds":[%d]}""".formatted(onionRow))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ingredientsDeducted").value(1))
                .andExpect(jsonPath("$.lotsUsedUp").value(1))
                .andExpect(jsonPath("$.steps[3].kind").value("SKIPPED")));
        assertThat((Object) JsonPath.read(result, "$.steps")).isEqualTo(JsonPath.read(previewSkip, "$.steps"));

        String pantry = body(getAs(me, "/api/pantry"));
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='돼지고기')].totalQty")).containsExactly(450);
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='돼지고기')].lots.length()")).containsExactly(1);
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='양파')].totalQty")).containsExactly(1);

        long cookLogId = ((Number) JsonPath.read(result, "$.cookLogId")).longValue();
        int events = jdbc.sql("SELECT count(*) FROM pantry_event WHERE cook_log_id = :id AND type = 'CONSUME'")
                .param("id", cookLogId).query(Integer.class).single();
        assertThat(events).isEqualTo(2); // 묶음 두 개에서 뺌
    }

    @Test
    void 인분을_늘리면_더_많이_빼고_모자라면_있는_만큼만() throws Exception {
        postJson(me, "/api/recipes/" + recipeId + "/cook", """
                {"servings":8}""")
                .andExpect(jsonPath("$.steps[0].need").value(800))
                .andExpect(jsonPath("$.steps[0].shortage").value(150));
        getAs(me, "/api/pantry").andExpect(jsonPath("$[?(@.ingredientName=='돼지고기')]").isEmpty());
    }

    @Test
    void 두_사람이_동시에_요리해도_사라진_차감이_없다() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (Login who : List.of(me, partner)) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson(who, "/api/recipes/" + recipeId + "/cook", "{}").andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();

        long ok = statuses.stream().filter(s -> s == 200).count();
        assertThat(statuses).allMatch(s -> s == 200 || s == 409);
        assertThat(ok).isGreaterThanOrEqualTo(1);
        // 성공한 만큼만 정확히 줄었다 (한 번에 200g)
        String pantry = body(getAs(me, "/api/pantry"));
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='돼지고기')].totalQty"))
                .containsExactly((int) (650 - 200 * ok));
        int logs = jdbc.sql("SELECT count(*) FROM cook_log WHERE recipe_id = :r").param("r", recipeId)
                .query(Integer.class).single();
        assertThat(logs).isEqualTo(ok); // 409난 쪽의 요리 기록도 함께 취소됐다
        System.out.println("[cook-race] statuses " + statuses);
    }
}
