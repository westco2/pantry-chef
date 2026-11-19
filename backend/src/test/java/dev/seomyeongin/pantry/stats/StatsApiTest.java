package dev.seomyeongin.pantry.stats;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.Fixtures;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class StatsApiTest extends IntegrationTest {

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
    void 버린_재료와_버린_비율() throws Exception {
        long eggs = addLot(me, ingredientId(me, "계란"), "10", "개", null);
        postJson(me, "/api/pantry/lots/" + eggs + "/discard", """
                {"qty":3,"unit":"개","reason":"깨짐"}""");
        postJson(me, "/api/pantry/lots/" + eggs + "/discard", "{}");
        long milk = addLot(me, ingredientId(me, "우유"), "1", "l", null);
        postJson(me, "/api/pantry/lots/" + milk + "/consume", """
                {"qty":1,"unit":"l"}""");

        getAs(me, "/api/stats")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pantry.lotsAdded").value(2))
                .andExpect(jsonPath("$.pantry.lotsUsedUp").value(1))
                .andExpect(jsonPath("$.pantry.lotsDiscarded").value(1))
                .andExpect(jsonPath("$.pantry.wasteRate").value(0.5))
                .andExpect(jsonPath("$.pantry.discarded[0].name").value("계란"))
                .andExpect(jsonPath("$.pantry.discarded[0].qty").value(10))
                .andExpect(jsonPath("$.pantry.discarded[0].times").value(2))
                .andExpect(jsonPath("$.receipts.editRate").doesNotExist()); // 데이터가 없으면 0%가 아니라 비움
    }

    @Test
    void 영수증_수정_비율과_모델별_통계() throws Exception {
        // 대파(맞게 읽음 → 사용자가 2개로 고침), 사전에 없는 버섯(사용자가 뺌), 봉투(AI도 뺌)
        llm.willReturn("""
                {"storeName":"마트","purchasedAt":null,"totalAmount":null,"items":[
                 {"rawName":"대파","qty":1,"price":null,"isIngredient":true,"ingredientName":"대파","amountPerItem":null,"unit":null},
                 {"rawName":"버섯","qty":1,"price":null,"isIngredient":true,"ingredientName":"%s","amountPerItem":100,"unit":"g"},
                 {"rawName":"봉투","qty":1,"price":null,"isIngredient":false,"ingredientName":null,"amountPerItem":null,"unit":null}]}"""
                .formatted(Fixtures.unique("버섯")));
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        worker.drain();
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/receipts/" + receiptId)), "$.lines[*].id");
        patchJson(me, "/api/receipts/" + receiptId + "/lines/" + ids.get(0), """
                {"qty":2}""");
        patchJson(me, "/api/receipts/" + receiptId + "/lines/" + ids.get(1), """
                {"excluded":true}""");
        postJson(me, "/api/receipts/" + receiptId + "/confirm", "").andExpect(status().isOk());

        getAs(me, "/api/stats")
                .andExpect(jsonPath("$.receipts.confirmed").value(1))
                .andExpect(jsonPath("$.receipts.aiLines").value(3))
                .andExpect(jsonPath("$.receipts.editedLines").value(2))
                .andExpect(jsonPath("$.receipts.editRate").value(0.667));

        getAs(me, "/api/ai/stats")
                .andExpect(jsonPath("$.models[0].model").value(FakeLlmClient.VISION_A))
                .andExpect(jsonPath("$.models[0].type").value("RECEIPT_PARSE"))
                .andExpect(jsonPath("$.models[0].jobs").value(1))
                .andExpect(jsonPath("$.models[0].outputValidRate").value(1.0))
                .andExpect(jsonPath("$.models[0].p50LatencyMs").value(FakeLlmClient.PROCESS_MS))
                .andExpect(jsonPath("$.models[0].receiptEditRate").value(0.667));
    }

    @Test
    void 기간이_잘못되면_400() throws Exception {
        getAs(me, "/api/stats?from=2026-11-10&to=2026-11-01")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RANGE"));
        getAs(me, "/api/stats?from=2020-01-01&to=2026-11-01").andExpect(status().isBadRequest());
    }
}
