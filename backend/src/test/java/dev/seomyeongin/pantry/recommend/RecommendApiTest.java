package dev.seomyeongin.pantry.recommend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.Fixtures;
import dev.seomyeongin.pantry.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 이 테스트만의 재료 X(곧 상함) · Y · Z로 레시피를 만들어, 다른 테스트의 레시피는 점수가 0이 되어 빠지게 한다.
 * 냉장고: X, Y
 * 요리1 = X + Y        → 보유 100%, 임박 X 사용          → 0.6 + 0.3       = 0.9
 * 요리4 = X + Z + Q    → 보유 1/3, 임박 사용, 부족 2      → 0.2 + 0.3 − 0.2 = 0.3
 * 요리2 = Y + Z        → 보유 1/2, 부족 1                → 0.3 − 0.1       = 0.2
 * 요리3 = Z + Q        → 보유 0 → 추천하지 않음
 */
class RecommendApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;

    private Login me;
    private String x, y;
    private long r1, r2, r4;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        x = Fixtures.unique("X재료");
        y = Fixtures.unique("Y재료");
        String z = Fixtures.unique("Z재료");
        String q = Fixtures.unique("Q재료");
        long xId = createIngredient(me, x, "COUNT", 2);   // 오늘 사면 D-2
        long yId = createIngredient(me, y, "COUNT", 30);
        createIngredient(me, z, "COUNT", 30);
        createIngredient(me, q, "COUNT", 30);
        addLot(me, xId, "2", "개", null);
        addLot(me, yId, "1", "개", null);

        r1 = recipe(Fixtures.unique("요리1"), x + ":1:개", y + ":1:개");
        r2 = recipe(Fixtures.unique("요리2"), y + ":1:개", z + ":1:개");
        recipe(Fixtures.unique("요리3"), z + ":1:개", q + ":1:개");
        r4 = recipe(Fixtures.unique("요리4"), x + ":1:개", z + ":1:개", q + ":1:개");
    }

    @Test
    void 가진_재료와_임박_재료를_많이_쓰는_요리부터() throws Exception {
        getAs(me, "/api/recommendations")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].recipeId").value(r1))
                .andExpect(jsonPath("$.items[0].score").value(0.9))
                .andExpect(jsonPath("$.items[0].expiringUsed[0]").value(x))
                .andExpect(jsonPath("$.items[1].recipeId").value(r4))
                .andExpect(jsonPath("$.items[1].missing").value(2))
                .andExpect(jsonPath("$.items[2].recipeId").value(r2))
                .andExpect(jsonPath("$.items[2].score").value(0.2))
                .andExpect(jsonPath("$.expiringSoon[0].name").value(x))
                .andExpect(jsonPath("$.expiringSoon[0].daysLeft").value(2))
                .andExpect(jsonPath("$.needMore").value(false));

        getAs(me, "/api/recommendations?maxMissing=1")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[1].recipeId").value(r2))
                .andExpect(jsonPath("$.needMore").value(true));
    }

    @Test
    void 가구에서_한_명이라도_싫어요한_레시피는_빼고_좋아요는_표시() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = com.jayway.jsonpath.JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code));

        putJson(partner, "/api/recipes/" + r1 + "/feedback", """
                {"rating":"DISLIKE"}""")
                .andExpect(jsonPath("$.mine").value("DISLIKE"));
        putJson(me, "/api/recipes/" + r2 + "/feedback", """
                {"rating":"LIKE"}""");

        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].recipeId").value(r4))
                .andExpect(jsonPath("$.items[1].liked").value(true));
        getAs(me, "/api/recipes/" + r1 + "/feedback")
                .andExpect(jsonPath("$.mine").doesNotExist())
                .andExpect(jsonPath("$.household[0].displayName").value("짝꿍"))
                .andExpect(jsonPath("$.household[0].rating").value("DISLIKE"));

        // 싫어요를 지우면 다시 추천된다
        putJson(partner, "/api/recipes/" + r1 + "/feedback", """
                {"rating":null}""");
        getAs(me, "/api/recommendations").andExpect(jsonPath("$.items[0].recipeId").value(r1));
    }

    @Test
    void 저장된_레시피가_모자라면_AI에게_요리_이름을_제안받는다() throws Exception {
        long jobId = longAt(postJson(me, "/api/recommendations/ai", "{}").andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.promptVersion").value("recommend-v1"))
                .andExpect(jsonPath("$.result.dishes.length()").value(2)) // 이름이 빈 제안은 버림
                .andExpect(jsonPath("$.result.dishes[0].name").value("대파계란볶음밥"));
        String prompt = llm.calls().get(llm.calls().size() - 1).prompt();
        assertThat(prompt).contains(x + " (D-2)").contains(y);

        Login empty = signupAndLogin("빈집");
        createHousehold(empty, "빈집");
        postJson(empty, "/api/recommendations/ai", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PANTRY_EMPTY"));
    }

    private long recipe(String dish, String... items) throws Exception {
        llm.willReturn(Fixtures.recipeJson(dish, items));
        long jobId = longAt(postJson(me, "/api/recipes/lookup", """
                {"dishName":"%s"}""".formatted(dish)).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        return longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");
    }
}
