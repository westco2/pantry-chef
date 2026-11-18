package dev.seomyeongin.pantry.pantry;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PantryApiTest extends IntegrationTest {

    private Login me;
    private long pork;
    private long greenOnion;

    @BeforeEach
    void setUp() throws Exception {
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        pork = firstIngredientId("돼지고기");
        greenOnion = firstIngredientId("대파");
    }

    @Test
    void kg으로_넣으면_g으로_저장하고_기본_유통기한을_붙인다() throws Exception {
        postJson(me, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":1.5,"unit":"kg","purchasedAt":"2026-11-01"}""".formatted(pork))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.qtyRemaining").value(1500))
                .andExpect(jsonPath("$.unit").value("g"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-04")); // 돼지고기 기본 3일
    }

    @Test
    void 목록은_재료별_합계이고_유통기한이_가까운_재료가_먼저() throws Exception {
        addLot(greenOnion, "1", "단", "2026-11-01", "2026-12-30");
        addLot(pork, "300", "g", "2026-11-01", "2026-11-20");
        addLot(pork, "200", "g", "2026-11-02", "2026-11-25");

        getAs(me, "/api/pantry")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].ingredientName").value("돼지고기"))
                .andExpect(jsonPath("$[0].totalQty").value(500))
                .andExpect(jsonPath("$[0].nearestExpiresAt").value("2026-11-20"))
                .andExpect(jsonPath("$[0].lots.length()").value(2))
                .andExpect(jsonPath("$[1].ingredientName").value("대파"));
    }

    @Test
    void 사용_버림_보정() throws Exception {
        long lot = addLot(pork, "600", "g", "2026-11-01", null);

        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":0.2,"unit":"kg"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qtyRemaining").value(400));

        patchJson(me, "/api/pantry/lots/" + lot, """
                {"qtyRemaining":350,"unit":"g"}""")
                .andExpect(jsonPath("$.qtyRemaining").value(350));

        postJson(me, "/api/pantry/lots/" + lot + "/discard", """
                {"reason":"상함"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qtyRemaining").value(0))
                .andExpect(jsonPath("$.status").value("DISCARDED"));

        getAs(me, "/api/pantry").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 단위_종류가_다르면_400() throws Exception {
        long lot = addLot(pork, "500", "g", "2026-11-01", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":1,"unit":"개"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNIT_MISMATCH"));
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":1,"unit":"컵"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_UNIT"));
    }

    @Test
    void 남은_양보다_많이_쓰면_400() throws Exception {
        long lot = addLot(greenOnion, "1", "단", "2026-11-01", null);
        postJson(me, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":2,"unit":"개"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EXCEEDS_REMAINING"));
    }

    @Test
    void 다른_가구의_냉장고는_보이지도_고쳐지지도_않는다() throws Exception {
        long lot = addLot(pork, "500", "g", "2026-11-01", null);

        Login stranger = signupAndLogin("남");
        createHousehold(stranger, "남의집");
        getAs(stranger, "/api/pantry").andExpect(jsonPath("$.length()").value(0));
        postJson(stranger, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOT_NOT_FOUND"));
    }

    @Test
    void 같은_가구_짝꿍은_같은_냉장고를_쓴다() throws Exception {
        long lot = addLot(pork, "500", "g", "2026-11-01", null);
        Login partner = signupAndLogin("짝꿍");
        String code = JsonPath.read(getAs(me, "/api/households/me").andReturn().getResponse().getContentAsString(),
                "$.inviteCode");
        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code)).andExpect(status().isOk());

        postJson(partner, "/api/pantry/lots/" + lot + "/consume", """
                {"qty":100,"unit":"g"}""")
                .andExpect(jsonPath("$.qtyRemaining").value(400));
        getAs(me, "/api/pantry").andExpect(jsonPath("$[0].totalQty").value(400));
    }

    private long addLot(long ingredientId, String qty, String unit, String purchasedAt, String expiresAt)
            throws Exception {
        String expires = expiresAt == null ? "null" : "\"" + expiresAt + "\"";
        return idOf(postJson(me, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":%s,"unit":"%s","purchasedAt":"%s","expiresAt":%s}"""
                .formatted(ingredientId, qty, unit, purchasedAt, expires))
                .andExpect(status().isCreated()));
    }

    private long firstIngredientId(String name) throws Exception {
        String res = getAs(me, "/api/ingredients?q=" + name).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(res, "$[0].id")).longValue();
    }
}
