package dev.seomyeongin.pantry.preference;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.support.Fixtures;
import dev.seomyeongin.pantry.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PreferenceApiTest extends IntegrationTest {

    private Login me;
    private String a, b, c;
    private long aId, bId, cId;

    @BeforeEach
    void setUp() throws Exception {
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        a = Fixtures.unique("A재료");
        b = Fixtures.unique("B재료");
        c = Fixtures.unique("C재료");
        aId = createIngredient(me, a, "COUNT", 7);
        bId = createIngredient(me, b, "COUNT", 7);
        cId = createIngredient(me, c, "COUNT", 7);
    }

    @Test
    void 처음에는_비어_있고_저장하면_통째로_바뀐다() throws Exception {
        getAs(me, "/api/me/preferences")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies.length()").value(0))
                .andExpect(jsonPath("$.avoids.length()").value(0));

        save(me, "[" + aId + "]", "[" + bId + "]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies[0].ingredientId").value(aId))
                .andExpect(jsonPath("$.allergies[0].name").value(a))
                .andExpect(jsonPath("$.avoids[0].name").value(b));

        // 같은 재료를 알레르기에서 기피로 옮기고 하나를 더하는 것도 통째로 바꾸기
        save(me, "[" + cId + "]", "[" + aId + "," + aId + "]")
                .andExpect(jsonPath("$.allergies.length()").value(1))
                .andExpect(jsonPath("$.allergies[0].name").value(c))
                .andExpect(jsonPath("$.avoids.length()").value(1)) // 같은 id가 두 번 와도 한 번만
                .andExpect(jsonPath("$.avoids[0].name").value(a));
        getAs(me, "/api/me/preferences").andExpect(jsonPath("$.avoids[0].name").value(a));

        save(me, "[]", "[]").andExpect(jsonPath("$.allergies.length()").value(0));
    }

    @Test
    void 한_재료를_양쪽에_넣거나_없는_재료면_400() throws Exception {
        save(me, "[" + aId + "]", "[" + bId + "]");
        save(me, "[" + aId + "]", "[" + aId + "]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PREFERENCE_CONFLICT"));
        save(me, "[" + aId + ",99999999]", "[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INGREDIENT_NOT_FOUND"));
        // 실패하면 이전 설정이 그대로
        getAs(me, "/api/me/preferences")
                .andExpect(jsonPath("$.allergies[0].name").value(a))
                .andExpect(jsonPath("$.avoids[0].name").value(b));
        putJson(me, "/api/me/preferences", "{\"allergyIds\":[1]}").andExpect(status().isBadRequest());
    }

    @Test
    void 가구_구성원별로_읽을_수_있고_다른_가구는_보이지_않는다() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code));
        Login stranger = signupAndLogin("남");
        createHousehold(stranger, "남의집");
        save(me, "[]", "[" + bId + "]");
        save(partner, "[" + aId + "]", "[]");
        save(stranger, "[" + cId + "]", "[]");

        getAs(me, "/api/households/me/preferences")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].displayName").value("명인"))
                .andExpect(jsonPath("$[0].avoids[0].name").value(b))
                .andExpect(jsonPath("$[0].allergies.length()").value(0))
                .andExpect(jsonPath("$[1].displayName").value("짝꿍"))
                .andExpect(jsonPath("$[1].allergies[0].name").value(a));

        Login loner = signupAndLogin("혼자");
        getAs(loner, "/api/households/me/preferences")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOUSEHOLD_REQUIRED"));
    }

    @Test
    void 같은_사람이_동시에_저장해도_500_없이_마지막_하나의_상태로_끝난다() throws Exception {
        int threads = 8;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            // 모두 같은 재료 a를 넣되 (같은 기본키), 나머지는 서로 다른 목록
            String allergy = i % 2 == 0 ? "[" + aId + "," + bId + "]" : "[" + aId + "]";
            String avoid = i % 2 == 0 ? "[]" : "[" + cId + "]";
            results.add(pool.submit(() -> {
                start.await();
                return save(me, allergy, avoid).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        for (var f : results) org.assertj.core.api.Assertions.assertThat(f.get(30, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(200);
        pool.shutdown();

        // 마지막에 이긴 요청 하나의 상태: (알레르기 a + b, 기피 없음) 또는 (알레르기 a, 기피 c). 둘이 섞이지 않는다
        String res = body(getAs(me, "/api/me/preferences"));
        java.util.Set<String> allergies = new java.util.HashSet<>(JsonPath.<java.util.List<String>>read(res, "$.allergies[*].name"));
        java.util.Set<String> avoids = new java.util.HashSet<>(JsonPath.<java.util.List<String>>read(res, "$.avoids[*].name"));
        boolean first = allergies.equals(java.util.Set.of(a, b)) && avoids.isEmpty();
        boolean second = allergies.equals(java.util.Set.of(a)) && avoids.equals(java.util.Set.of(c));
        org.assertj.core.api.Assertions.assertThat(first || second).isTrue();
    }

    private org.springframework.test.web.servlet.ResultActions save(Login who, String allergyIds, String avoidIds)
            throws Exception {
        return putJson(who, "/api/me/preferences", """
                {"allergyIds":%s,"avoidIds":%s}""".formatted(allergyIds, avoidIds));
    }
}
