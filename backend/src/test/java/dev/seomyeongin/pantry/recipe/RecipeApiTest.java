package dev.seomyeongin.pantry.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class RecipeApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;

    private Login me;
    /** 레시피는 가구끼리 함께 쓰므로 테스트마다 다른 요리 이름을 쓴다. */
    private String dish;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        dish = "김치찌개" + UUID.randomUUID().toString().substring(0, 6);
    }

    @Test
    void 처음_찾으면_AI가_만들고_다음부터는_저장된_레시피를_바로_준다() throws Exception {
        long jobId = longAt(lookup(dish, null, false).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        ResultActions job = getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.promptVersion").value("recipe-v1"))
                .andExpect(jsonPath("$.result.ingredients").value(8)); // 물은 뺌
        long recipeId = longAt(job, "$.result.recipeId");
        assertThat(llm.calls()).hasSize(1);
        assertThat(llm.calls().get(0).images()).isEmpty();
        assertThat(llm.calls().get(0).prompt()).contains(dish);

        // 띄어쓰기가 달라도 같은 요리 → AI를 다시 부르지 않는다
        String spaced = dish.substring(0, 2) + " " + dish.substring(2);
        lookup(spaced, null, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipeId").value(recipeId))
                .andExpect(jsonPath("$.jobId").doesNotExist());
        assertThat(llm.calls()).hasSize(1);
    }

    @Test
    void 냉장고와_비교해_있음_모자람_없음_확인필요를_붙인다() throws Exception {
        addLot("김치", "1", "kg");
        addLot("돼지고기", "100", "g");
        long recipeId = createRecipe(dish);

        getAs(me, "/api/recipes/" + recipeId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("김치찌개"))
                .andExpect(jsonPath("$.servings").value(2))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.ingredients[0].status").value("HAVE"))
                .andExpect(jsonPath("$.ingredients[1].status").value("SHORT"))
                .andExpect(jsonPath("$.ingredients[1].shortQty").value(100))
                .andExpect(jsonPath("$.ingredients[2].unit").value("개"))           // "모" → 개
                .andExpect(jsonPath("$.ingredients[2].status").value("MISSING"))
                .andExpect(jsonPath("$.ingredients[4].status").value("UNKNOWN"))    // 고춧가루: 사전에 없음
                .andExpect(jsonPath("$.ingredients[5].needQty").value(15))          // 간장 1큰술 = 15ml
                .andExpect(jsonPath("$.ingredients[6].optional").value(true))
                .andExpect(jsonPath("$.summary.have").value(1))
                .andExpect(jsonPath("$.summary.shortage").value(1))
                .andExpect(jsonPath("$.summary.missing").value(4))
                .andExpect(jsonPath("$.summary.unknown").value(2));

        // 4인분이면 김치 600g도 충분, 돼지고기는 300g 모자람
        getAs(me, "/api/recipes/" + recipeId + "?servings=4")
                .andExpect(jsonPath("$.ingredients[0].qty").value(600))
                .andExpect(jsonPath("$.ingredients[0].status").value("HAVE"))
                .andExpect(jsonPath("$.ingredients[1].shortQty").value(300));

        // 다른 가구는 같은 레시피를 자기 냉장고 기준으로 본다
        Login other = signupAndLogin("남");
        createHousehold(other, "남의집");
        getAs(other, "/api/recipes/" + recipeId).andExpect(jsonPath("$.summary.have").value(0));
    }

    @Test
    void 같은_요리를_동시에_찾아도_작업은_하나만_생긴다() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code)).andExpect(status().isOk());

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Login who = i % 2 == 0 ? me : partner;
            results.add(pool.submit(() -> {
                start.await();
                return longAt(lookup(who, dish, null, false).andExpect(status().isAccepted()), "$.jobId");
            }));
        }
        start.countDown();
        Set<Long> jobIds = new HashSet<>();
        for (Future<Long> f : results) jobIds.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        System.out.println("[recipe-dedupe] " + threads + " concurrent lookups → jobs " + jobIds);
        assertThat(jobIds).hasSize(1);

        worker.drain();
        assertThat(llm.calls()).hasSize(1);
    }

    @Test
    void 요리가_아니면_다시_시도하지_않고_실패() throws Exception {
        llm.willReturn("""
                {"isDish":false,"name":"","servings":2,"cookTimeMin":null,"difficulty":null,"ingredients":[],"steps":[]}""");
        long jobId = longAt(lookup("아이폰" + dish, null, false), "$.jobId");
        worker.drain();
        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.outputValid").value(true))
                .andExpect(jsonPath("$.error").value(containsString("요리 이름으로 보기 어려워요")));
    }

    @Test
    void 다시_만들면_새_레시피가_생기고_이후에는_최신을_준다() throws Exception {
        long first = createRecipe(dish);
        long textOnly = modelId(FakeLlmClient.TEXT_ONLY); // 레시피는 이미지가 필요 없다
        long jobId = longAt(lookup(dish, textOnly, true).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        long second = longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");

        assertThat(second).isNotEqualTo(first);
        assertThat(llm.calls().get(llm.calls().size() - 1).model()).isEqualTo(FakeLlmClient.TEXT_ONLY);
        lookup(dish, null, false).andExpect(jsonPath("$.recipeId").value(second));
        getAs(me, "/api/recipes/" + second).andExpect(jsonPath("$.model").value(FakeLlmClient.TEXT_ONLY));
    }

    @Test
    void 확인필요_재료를_연결하면_별칭으로_배우고_다음_레시피부터_바로_연결된다() throws Exception {
        // 재료 사전은 테스트끼리 함께 쓰므로 이 테스트만의 이름을 쓴다
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String aiName = "비법양념" + suffix;
        String canonical = "양념장" + suffix;
        long sauce = idOf(postJson(me, "/api/ingredients", """
                {"name":"%s","category":"조미료","unitType":"VOLUME"}""".formatted(canonical))
                .andExpect(status().isCreated()));
        String recipeJson = """
                {"isDish":true,"name":"비빔국수","servings":2,"cookTimeMin":15,"difficulty":"쉬움","ingredients":[
                 {"name":"%s","qty":2,"unit":"큰술","optional":false}],"steps":["면을 삶아 양념에 비빈다"]}"""
                .formatted(aiName);
        llm.willReturn(recipeJson);
        long recipeId = createRecipe(dish);
        long row = longAt(getAs(me, "/api/recipes/" + recipeId)
                .andExpect(jsonPath("$.ingredients[0].status").value("UNKNOWN")), "$.ingredients[0].id");

        postJson(me, "/api/recipes/" + recipeId + "/ingredients/" + row + "/link", """
                {"ingredientId":%d}""".formatted(sauce))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ingredients[0].ingredientName").value(canonical))
                .andExpect(jsonPath("$.ingredients[0].status").value("MISSING"))
                .andExpect(jsonPath("$.ingredients[0].shortQty").value(30)); // 2큰술 = 30ml

        llm.willReturn(recipeJson);
        long next = createRecipe(dish + "2");
        getAs(me, "/api/recipes/" + next).andExpect(jsonPath("$.ingredients[0].ingredientName").value(canonical));
    }

    @Test
    void 잘못된_인분과_없는_레시피() throws Exception {
        long recipeId = createRecipe(dish);
        getAs(me, "/api/recipes/" + recipeId + "?servings=0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SERVINGS"));
        getAs(me, "/api/recipes/999999999").andExpect(status().isNotFound());
        lookup(" ", null, false).andExpect(status().isBadRequest());
    }

    @Test
    void 가구_구성원의_알레르기_기피를_재료_줄과_요약에_붙인다() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code));
        long recipeId = createRecipe(dish);
        long pork = ingredientId(me, "돼지고기");
        long kimchi = ingredientId(me, "김치");
        putJson(partner, "/api/me/preferences", """
                {"allergyIds":[%d],"avoidIds":[]}""".formatted(pork)).andExpect(status().isOk());
        putJson(me, "/api/me/preferences", """
                {"allergyIds":[],"avoidIds":[%d]}""".formatted(kimchi)).andExpect(status().isOk());

        getAs(me, "/api/recipes/" + recipeId)
                .andExpect(jsonPath("$.ingredients[0].avoidOf[0]").value("명인"))
                .andExpect(jsonPath("$.ingredients[0].allergyOf.length()").value(0))
                .andExpect(jsonPath("$.ingredients[1].allergyOf[0]").value("짝꿍"))
                .andExpect(jsonPath("$.ingredients[1].avoidOf.length()").value(0))
                .andExpect(jsonPath("$.ingredients[2].allergyOf.length()").value(0))
                .andExpect(jsonPath("$.allergyWarnings.length()").value(1))
                .andExpect(jsonPath("$.allergyWarnings[0].name").value("돼지고기"))
                .andExpect(jsonPath("$.allergyWarnings[0].who[0]").value("짝꿍"));

        // 다른 가구가 보면 두 사람의 설정은 보이지 않는다
        Login other = signupAndLogin("남");
        createHousehold(other, "남의집");
        getAs(other, "/api/recipes/" + recipeId)
                .andExpect(jsonPath("$.allergyWarnings.length()").value(0))
                .andExpect(jsonPath("$.ingredients[0].avoidOf.length()").value(0));
    }

    private long createRecipe(String name) throws Exception {
        long jobId = longAt(lookup(name, null, false).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        return longAt(getAs(me, "/api/jobs/" + jobId).andExpect(jsonPath("$.status").value("DONE")), "$.result.recipeId");
    }

    private ResultActions lookup(String name, Long modelId, boolean regenerate) throws Exception {
        return lookup(me, name, modelId, regenerate);
    }

    private ResultActions lookup(Login who, String name, Long modelId, boolean regenerate) throws Exception {
        return postJson(who, "/api/recipes/lookup", """
                {"dishName":"%s","modelId":%s,"regenerate":%s}""".formatted(name, modelId, regenerate));
    }

    private void addLot(String ingredient, String qty, String unit) throws Exception {
        postJson(me, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":%s,"unit":"%s"}""".formatted(ingredientId(me, ingredient), qty, unit))
                .andExpect(status().isCreated());
    }

    private long modelId(String name) throws Exception {
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/ai/models")), "$[?(@.name=='" + name + "')].id");
        return ids.get(0).longValue();
    }
}
