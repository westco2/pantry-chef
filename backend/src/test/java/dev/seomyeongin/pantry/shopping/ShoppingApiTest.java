package dev.seomyeongin.pantry.shopping;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ShoppingApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;

    private Login me;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
    }

    @Test
    void 레시피에서_모자란_재료만_모자란_만큼_담고_다시_담으면_합친다() throws Exception {
        postJson(me, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":1,"unit":"kg"}""".formatted(ingredientId(me, "김치")));
        postJson(me, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":100,"unit":"g"}""".formatted(ingredientId(me, "돼지고기")));
        long recipeId = createRecipe();

        postJson(me, "/api/shopping-items/from-recipe/" + recipeId, "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(4))       // 돼지고기(모자람), 두부, 대파, 간장
                .andExpect(jsonPath("$.merged").value(0))
                .andExpect(jsonPath("$.skippedUnknown.length()").value(2)); // 고춧가루, 소금

        List<Object> items = JsonPath.read(body(getAs(me, "/api/shopping-items")), "$");
        org.assertj.core.api.Assertions.assertThat(items).hasSize(4);
        getAs(me, "/api/shopping-items")
                .andExpect(jsonPath("$[0].name").value("돼지고기"))
                .andExpect(jsonPath("$[0].qty").value(100))
                .andExpect(jsonPath("$[0].unit").value("g"))
                .andExpect(jsonPath("$[0].sourceRecipeName").value("김치찌개"))
                .andExpect(jsonPath("$[3].name").value("간장"))
                .andExpect(jsonPath("$[3].qty").value(15))
                .andExpect(jsonPath("$[3].unit").value("ml"));

        // 한 번 더 담으면 줄이 늘지 않고 양이 더해진다
        postJson(me, "/api/shopping-items/from-recipe/" + recipeId, "{}")
                .andExpect(jsonPath("$.added").value(0))
                .andExpect(jsonPath("$.merged").value(4));
        // 직접 0.5kg을 더하면 g으로 바꿔 합친다
        postJson(me, "/api/shopping-items", """
                {"ingredientId":%d,"qty":0.5,"unit":"kg"}""".formatted(ingredientId(me, "돼지고기")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.qty").value(700))
                .andExpect(jsonPath("$.unit").value("g"));
        getAs(me, "/api/shopping-items").andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    void 없어도_되는_재료는_원할_때만_담는다() throws Exception {
        long recipeId = createRecipe();
        postJson(me, "/api/shopping-items/from-recipe/" + recipeId, """
                {"includeOptional":true}""")
                .andExpect(jsonPath("$.added").value(6)); // 김치, 돼지고기, 두부, 대파, 간장 + 없어도 되는 양파
    }

    @Test
    void 사전에_없는_것도_이름만으로_담고_체크_삭제_산_것_지우기() throws Exception {
        long paper = idOf(postJson(me, "/api/shopping-items", """
                {"name":"키친타월"}""").andExpect(status().isCreated()));
        postJson(me, "/api/shopping-items", """
                {"name":"키친 타월"}""").andExpect(jsonPath("$.id").value(paper)); // 같은 이름은 합침
        long egg = idOf(postJson(me, "/api/shopping-items", """
                {"ingredientId":%d,"qty":10,"unit":"개"}""".formatted(ingredientId(me, "계란"))));

        patchJson(me, "/api/shopping-items/" + paper, """
                {"checked":true}""").andExpect(jsonPath("$.checked").value(true));
        getAs(me, "/api/shopping-items")
                .andExpect(jsonPath("$[0].id").value(egg))    // 살 것 먼저
                .andExpect(jsonPath("$[1].checked").value(true));

        deleteAs(me, "/api/shopping-items/checked").andExpect(status().isNoContent());
        getAs(me, "/api/shopping-items").andExpect(jsonPath("$.length()").value(1));
        deleteAs(me, "/api/shopping-items/" + egg).andExpect(status().isNoContent());
        getAs(me, "/api/shopping-items").andExpect(jsonPath("$.length()").value(0));

        postJson(me, "/api/shopping-items", "{}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NAME_REQUIRED"));
        postJson(me, "/api/shopping-items", """
                {"ingredientId":%d,"qty":1,"unit":"개"}""".formatted(ingredientId(me, "돼지고기")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UNIT_MISMATCH"));
    }

    @Test
    void 영수증을_확정하면_산_재료는_목록에서_체크된다() throws Exception {
        postJson(me, "/api/shopping-items", """
                {"ingredientId":%d,"qty":1,"unit":"개"}""".formatted(ingredientId(me, "대파")));
        postJson(me, "/api/shopping-items", """
                {"name":"키친타월"}""");

        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        worker.drain();
        // 사전에 없는 두 줄(삼겹살, 깐마늘)은 빼고 확정
        List<Number> lineIds = JsonPath.read(body(getAs(me, "/api/receipts/" + receiptId)),
                "$.lines[?(@.problems.length() > 0)].id");
        for (Number id : lineIds) {
            patchJson(me, "/api/receipts/" + receiptId + "/lines/" + id, """
                    {"excluded":true}""");
        }
        postJson(me, "/api/receipts/" + receiptId + "/confirm", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shoppingChecked").value(1));

        getAs(me, "/api/shopping-items")
                .andExpect(jsonPath("$[0].name").value("키친타월"))
                .andExpect(jsonPath("$[0].checked").value(false))
                .andExpect(jsonPath("$[1].name").value("대파"))
                .andExpect(jsonPath("$[1].checked").value(true));
    }

    @Test
    void 다른_가구의_목록은_보이지도_고쳐지지도_않는다() throws Exception {
        long item = idOf(postJson(me, "/api/shopping-items", """
                {"name":"우유"}"""));
        Login stranger = signupAndLogin("남");
        createHousehold(stranger, "남의집");
        getAs(stranger, "/api/shopping-items").andExpect(jsonPath("$.length()").value(0));
        patchJson(stranger, "/api/shopping-items/" + item, """
                {"checked":true}""").andExpect(status().isNotFound());
        deleteAs(stranger, "/api/shopping-items/" + item).andExpect(status().isNotFound());
    }

    private long createRecipe() throws Exception {
        String dish = "김치찌개" + UUID.randomUUID().toString().substring(0, 6);
        long jobId = longAt(postJson(me, "/api/recipes/lookup", """
                {"dishName":"%s"}""".formatted(dish)).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        return longAt(getAs(me, "/api/jobs/" + jobId), "$.result.recipeId");
    }
}
