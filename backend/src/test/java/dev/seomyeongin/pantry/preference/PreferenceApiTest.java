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

    private org.springframework.test.web.servlet.ResultActions save(Login who, String allergyIds, String avoidIds)
            throws Exception {
        return putJson(who, "/api/me/preferences", """
                {"allergyIds":%s,"avoidIds":%s}""".formatted(allergyIds, avoidIds));
    }
}
