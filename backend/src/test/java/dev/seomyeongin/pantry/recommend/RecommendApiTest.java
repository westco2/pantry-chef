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
    private String x, y, z;
    private long r1, r2, r4;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        x = Fixtures.unique("X재료");
        y = Fixtures.unique("Y재료");
        z = Fixtures.unique("Z재료");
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
                .andExpect(jsonPath("$.promptVersion").value("recommend-v2"))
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

    @Test
    void 가구_누구라도_알레르기인_재료가_든_요리는_빠진다() throws Exception {
        Login partner = joinPartner();
        long zId = ingredientId(me, z);
        allergy(partner, zId);

        // Z가 든 요리2 · 요리4는 빠지고, 가진 재료를 안 쓰는 요리3은 어차피 안 나오므로 세지 않는다
        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].recipeId").value(r1))
                .andExpect(jsonPath("$.excludedForAllergy").value(2));

        // 알레르기를 풀면 다시 추천된다
        putJson(partner, "/api/me/preferences", """
                {"allergyIds":[],"avoidIds":[]}""");
        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.excludedForAllergy").value(0));
    }

    @Test
    void 없어도_되는_재료만_알레르기여도_뺀다() throws Exception {
        String w = Fixtures.unique("W재료");
        long wId = createIngredient(me, w, "COUNT", 30);
        long r5 = recipe(Fixtures.unique("요리5"), x + ":1:개", w + ":1:개:optional");
        getAs(me, "/api/recommendations").andExpect(jsonPath("$.items[?(@.recipeId==" + r5 + ")]").exists());

        allergy(me, wId);
        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items[?(@.recipeId==" + r5 + ")]").doesNotExist())
                .andExpect(jsonPath("$.excludedForAllergy").value(1));
    }

    @Test
    void 기피_재료가_든_요리는_남고_경고와_감점이_붙는다() throws Exception {
        Login partner = joinPartner();
        long yId = ingredientId(me, y);
        putJson(partner, "/api/me/preferences", """
                {"allergyIds":[],"avoidIds":[%d]}""".formatted(yId)).andExpect(status().isOk());

        // 요리1(X+Y) 0.9 → 0.8, 요리2(Y+Z) 0.2 → 0.1, 요리4는 Y가 없어 그대로
        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.excludedForAllergy").value(0))
                .andExpect(jsonPath("$.items[0].recipeId").value(r1))
                .andExpect(jsonPath("$.items[0].score").value(0.8))
                .andExpect(jsonPath("$.items[0].avoidWarnings[0].name").value(y))
                .andExpect(jsonPath("$.items[0].avoidWarnings[0].who[0]").value("짝꿍"))
                .andExpect(jsonPath("$.items[1].recipeId").value(r4))
                .andExpect(jsonPath("$.items[1].avoidWarnings.length()").value(0))
                .andExpect(jsonPath("$.items[2].recipeId").value(r2))
                .andExpect(jsonPath("$.items[2].score").value(0.1));
    }

    @Test
    void 다른_가구_사람의_알레르기와_기피는_영향이_없다() throws Exception {
        Login stranger = signupAndLogin("남");
        createHousehold(stranger, "남의집");
        putJson(stranger, "/api/me/preferences", """
                {"allergyIds":[%d],"avoidIds":[%d]}""".formatted(ingredientId(me, x), ingredientId(me, y)))
                .andExpect(status().isOk());

        getAs(me, "/api/recommendations")
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].score").value(0.9))
                .andExpect(jsonPath("$.excludedForAllergy").value(0));
    }

    @Test
    void AI_제안_프롬프트에_가구의_알레르기_재료를_넣는다() throws Exception {
        Login partner = joinPartner();
        allergy(partner, ingredientId(me, z));
        long jobId = longAt(postJson(me, "/api/recommendations/ai", "{}"), "$.jobId");
        worker.drain();
        getAs(me, "/api/jobs/" + jobId).andExpect(jsonPath("$.status").value("DONE"));
        assertThat(llm.calls().get(llm.calls().size() - 1).prompt())
                .contains("알레르기 재료: " + z).contains("제안하지 말 것");

        // 알레르기가 없으면 그 줄이 없다
        putJson(partner, "/api/me/preferences", """
                {"allergyIds":[],"avoidIds":[]}""");
        postJson(me, "/api/recommendations/ai", "{}");
        worker.drain();
        assertThat(llm.calls().get(llm.calls().size() - 1).prompt()).doesNotContain("알레르기 재료");
    }

    @Test
    void 모델이_알레르기_재료를_쓰는_요리를_제안해도_결과에서_뺀다_별칭_포함() throws Exception {
        Login partner = joinPartner();
        allergy(partner, ingredientId(me, "계란"));
        llm.willReturn("""
                {"dishes":[
                 {"name":"달걀말이","reason":"별칭으로 적은 알레르기 재료","uses":["달걀","대파"]},
                 {"name":"계란찜","reason":"사전 이름 그대로","uses":["계란"]},
                 {"name":"대파전","reason":"안전","uses":["대파","부침가루"]}]}""");
        long jobId = longAt(postJson(me, "/api/recommendations/ai", "{}"), "$.jobId");
        worker.drain();
        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.result.dishes.length()").value(1))
                .andExpect(jsonPath("$.result.dishes[0].name").value("대파전"));
    }

    private Login joinPartner() throws Exception {
        Login partner = signupAndLogin("짝꿍");
        String code = com.jayway.jsonpath.JsonPath.read(body(getAs(me, "/api/households/me")), "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code));
        return partner;
    }

    private void allergy(Login who, long ingredientId) throws Exception {
        putJson(who, "/api/me/preferences", """
                {"allergyIds":[%d],"avoidIds":[]}""".formatted(ingredientId)).andExpect(status().isOk());
    }

    private long recipe(String dish, String... items) throws Exception {
        llm.willReturn(Fixtures.recipeJson(dish, items));
        long jobId = longAt(postJson(me, "/api/recipes/lookup", """
                {"dishName":"%s"}""".formatted(dish)).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        return longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");
    }
}
