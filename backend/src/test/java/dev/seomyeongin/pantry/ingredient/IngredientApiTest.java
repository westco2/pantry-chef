package dev.seomyeongin.pantry.ingredient;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IngredientApiTest extends IntegrationTest {

    @Test
    void 별칭으로도_찾는다() throws Exception {
        Login me = signupAndLogin("명인");
        getAs(me, "/api/ingredients?q=파")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("대파"))   // 별칭 "파"가 정확히 일치
                .andExpect(jsonPath("$[0].baseUnit").value("개"));
        getAs(me, "/api/ingredients?q=달걀").andExpect(jsonPath("$[0].name").value("계란"));
    }

    @Test
    void 이미_있는_이름이나_별칭으로는_새_재료를_만들_수_없다() throws Exception {
        Login me = signupAndLogin("명인");
        postJson(me, "/api/ingredients", """
                {"name":"달 걀","category":"유제품","unitType":"COUNT"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INGREDIENT_EXISTS"));
    }

    @Test
    void 새_재료에_별칭을_붙이면_그_이름으로_찾힌다() throws Exception {
        Login me = signupAndLogin("명인");
        String name = "테스트재료" + UUID.randomUUID().toString().substring(0, 8);
        long id = idOf(postJson(me, "/api/ingredients", """
                {"name":"%s","category":"채소","unitType":"WEIGHT","defaultShelfLifeDays":5}""".formatted(name))
                .andExpect(status().isCreated()));

        String alias = "별칭" + UUID.randomUUID().toString().substring(0, 8);
        postJson(me, "/api/ingredients/" + id + "/aliases", """
                {"alias":"%s"}""".formatted(alias))
                .andExpect(status().isOk());
        getAs(me, "/api/ingredients?q=" + alias).andExpect(jsonPath("$[0].id").value(id));

        // 다른 재료의 이름은 별칭으로 붙일 수 없다
        postJson(me, "/api/ingredients/" + id + "/aliases", """
                {"alias":"대파"}""")
                .andExpect(status().isConflict());
    }
}
