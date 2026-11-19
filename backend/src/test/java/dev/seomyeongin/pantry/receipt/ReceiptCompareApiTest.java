package dev.seomyeongin.pantry.receipt;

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

/**
 * 정답(확정한 영수증): 대파 1개, 우유 1 l(AI는 2 l로 읽어 사용자가 고침), 새송이 200g(AI 이름 "버섯"을 사용자가 연결).
 * 처음 인식: 고치지 않은 줄 1/3. 모델 A로 다시: 버섯은 배운 별칭으로 맞힘, 우유 양 틀림 → 2/3.
 * 모델 B: 대파를 빠뜨리고, 우유는 맞히고, 버섯 양(100g)은 틀림 → 1/3.
 */
class ReceiptCompareApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient jdbc;

    private Login me;
    private String receiptJson;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        receiptJson = receipt(Fixtures.unique("버섯"), true);
    }

    @Test
    void 확정한_영수증을_정답으로_모델마다_정확도를_낸다() throws Exception {
        long receiptId = confirmedReceipt();
        llm.willReturn(receiptJson);
        llm.willReturn(receiptJson.replace("{\"rawName\":\"대파\"", "{\"rawName\":\"생략\"")
                .replace("\"qty\":2,\"price\":5960", "\"qty\":1,\"price\":5960")
                .replace("\"amountPerItem\":200", "\"amountPerItem\":100"));
        long a = modelId(FakeLlmClient.VISION_A);
        long b = modelId(FakeLlmClient.VISION_B);
        postJson(me, "/api/receipts/" + receiptId + "/compare", """
                {"modelIds":[%d,%d]}""".formatted(a, b))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].model").value(FakeLlmClient.VISION_B));
        getAs(me, "/api/receipts/" + receiptId + "/compare")
                .andExpect(jsonPath("$.results[0].status").value("QUEUED"))
                .andExpect(jsonPath("$.results[0].accuracy").doesNotExist());
        worker.drain();

        getAs(me, "/api/receipts/" + receiptId + "/compare")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.truthLines").value(3))
                .andExpect(jsonPath("$.baseline.model").value(FakeLlmClient.VISION_A))
                .andExpect(jsonPath("$.baseline.uneditedLines").value(1))
                .andExpect(jsonPath("$.baseline.accuracy").value(0.333))
                .andExpect(jsonPath("$.results[0].model").value(FakeLlmClient.VISION_A))
                .andExpect(jsonPath("$.results[0].found").value(3))
                .andExpect(jsonPath("$.results[0].ingredientCorrect").value(3))
                .andExpect(jsonPath("$.results[0].qtyCorrect").value(2))
                .andExpect(jsonPath("$.results[0].accuracy").value(0.667))
                .andExpect(jsonPath("$.results[0].latencyMs").value(FakeLlmClient.PROCESS_MS))
                .andExpect(jsonPath("$.results[1].found").value(2))
                .andExpect(jsonPath("$.results[1].accuracy").value(0.333));

        // 비교는 영수증과 냉장고를 바꾸지 않는다
        getAs(me, "/api/receipts/" + receiptId).andExpect(jsonPath("$.status").value("CONFIRMED"));
        getAs(me, "/api/pantry").andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void 원본_사진이_없으면_비교를_시작하지_않고_이유를_알려준다() throws Exception {
        long receiptId = confirmedReceipt();
        String path = jdbc.sql("SELECT image_path FROM receipt WHERE id = :id").param("id", receiptId)
                .query(String.class).single();
        java.nio.file.Files.delete(java.nio.file.Path.of("build/test-uploads").resolve(path));
        postJson(me, "/api/receipts/" + receiptId + "/compare", """
                {"modelIds":[%d]}""".formatted(modelId(FakeLlmClient.VISION_A)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECEIPT_IMAGE_MISSING"));
    }

    @Test
    void 확정하지_않은_영수증은_비교할_수_없다() throws Exception {
        llm.willReturn(receiptJson);
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        worker.drain();
        postJson(me, "/api/receipts/" + receiptId + "/compare", """
                {"modelIds":[%d]}""".formatted(modelId(FakeLlmClient.VISION_A)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_CONFIRMED"));
    }

    private long confirmedReceipt() throws Exception {
        String canonical = Fixtures.unique("새송이");
        long mushroom = createIngredient(me, canonical, "WEIGHT", 7);
        llm.willReturn(receiptJson);
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        worker.drain();
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/receipts/" + receiptId)), "$.lines[*].id");
        patchJson(me, "/api/receipts/" + receiptId + "/lines/" + ids.get(1), """
                {"qty":1}""");
        patchJson(me, "/api/receipts/" + receiptId + "/lines/" + ids.get(2), """
                {"ingredientId":%d}""".formatted(mushroom));
        postJson(me, "/api/receipts/" + receiptId + "/confirm", "").andExpect(status().isOk());
        return receiptId;
    }

    private static String receipt(String mushroomName, boolean unused) {
        return """
                {"storeName":"마트","purchasedAt":null,"totalAmount":null,"items":[
                 {"rawName":"대파","qty":1,"price":2980,"isIngredient":true,"ingredientName":"대파","amountPerItem":null,"unit":null},
                 {"rawName":"서울우유 1L","qty":2,"price":5960,"isIngredient":true,"ingredientName":"우유","amountPerItem":1,"unit":"l"},
                 {"rawName":"버섯 200g","qty":1,"price":3000,"isIngredient":true,"ingredientName":"%s","amountPerItem":200,"unit":"g"}]}"""
                .formatted(mushroomName);
    }

    private long modelId(String name) throws Exception {
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/ai/models")), "$[?(@.name=='" + name + "')].id");
        return ids.get(0).longValue();
    }
}
