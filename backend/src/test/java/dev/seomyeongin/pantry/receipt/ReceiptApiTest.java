package dev.seomyeongin.pantry.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.ai.LlmClient.LlmException;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class ReceiptApiTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;

    private Login me;
    private final String yesterday = LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1).toString();

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain(); // 다른 테스트가 남긴 작업을 먼저 비운다
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
    }

    @Test
    void 올리면_202와_작업번호를_주고_워커가_인식하면_품목별_제안이_생긴다() throws Exception {
        ResultActions upload = uploadReceipt(me, fakeJpeg(), null).andExpect(status().isAccepted());
        long receiptId = longAt(upload, "$.receiptId");
        long jobId = longAt(upload, "$.jobId");

        getAs(me, "/api/receipts/" + receiptId)
                .andExpect(jsonPath("$.status").value("UPLOADED"))
                .andExpect(jsonPath("$.jobStatus").value("QUEUED"));

        worker.drain();

        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_A))
                .andExpect(jsonPath("$.promptVersion").value("receipt-v1"))
                .andExpect(jsonPath("$.latencyMs").value(FakeLlmClient.PROCESS_MS))
                .andExpect(jsonPath("$.outputValid").value(true))
                .andExpect(jsonPath("$.result.lines").value(6))
                .andExpect(jsonPath("$.result.matchedIngredients").value(3));

        getAs(me, "/api/receipts/" + receiptId)
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.storeName").value("동네마트"))
                .andExpect(jsonPath("$.purchasedAt").value(yesterday))
                .andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_A))
                .andExpect(jsonPath("$.canConfirm").value(false))
                .andExpect(jsonPath("$.lines.length()").value(6))
                // 대파: 사전에 바로 연결, 용량이 없으니 1개, 기본 유통기한 7일
                .andExpect(jsonPath("$.lines[0].suggestion.ingredientName").value("대파"))
                .andExpect(jsonPath("$.lines[0].qty").value(1))
                .andExpect(jsonPath("$.lines[0].unit").value("개"))
                .andExpect(jsonPath("$.lines[0].expiresAt").value(LocalDate.parse(yesterday).plusDays(7).toString()))
                .andExpect(jsonPath("$.lines[0].problems.length()").value(0))
                // 삼겹살: 사전에 없는 이름 → 사용자가 골라야 함
                .andExpect(jsonPath("$.lines[1].suggestion.name").value("삼겹살"))
                .andExpect(jsonPath("$.lines[1].ingredientId").doesNotExist())
                .andExpect(jsonPath("$.lines[1].problems[0]").value("NO_INGREDIENT"))
                // 우유 1L × 2
                .andExpect(jsonPath("$.lines[2].qty").value(2))
                .andExpect(jsonPath("$.lines[2].unit").value("l"))
                // 봉투는 재료가 아니라 빼 둠
                .andExpect(jsonPath("$.lines[4].excluded").value(true))
                .andExpect(jsonPath("$.lines[4].problems.length()").value(0))
                // "달걀" → 별칭으로 계란
                .andExpect(jsonPath("$.lines[5].ingredientName").value("계란"))
                .andExpect(jsonPath("$.lines[5].qty").value(30));

        assertThat(llm.calls()).hasSize(1);
        assertThat(llm.calls().get(0).images()).hasSize(1);
        assertThat(llm.calls().get(0).jsonSchema()).containsKey("properties");
    }

    @Test
    void 고치고_확정하면_냉장고에_들어가고_고친_이름은_별칭으로_배운다() throws Exception {
        long receiptId = uploadAndParse();
        List<Long> lines = lineIds(receiptId);
        long pork = ingredientId(me, "돼지고기");
        long garlic = ingredientId(me, "마늘");

        patchJson(me, url(receiptId, lines.get(1)), """
                {"ingredientId":%d}""".formatted(pork))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[1].ingredientName").value("돼지고기"))
                .andExpect(jsonPath("$.lines[1].expiresAt").value(LocalDate.parse(yesterday).plusDays(3).toString()));
        patchJson(me, url(receiptId, lines.get(3)), """
                {"ingredientId":%d}""".formatted(garlic));
        patchJson(me, url(receiptId, lines.get(2)), """
                {"qty":1}""") // 실제로는 우유 1개만 샀다
                .andExpect(jsonPath("$.canConfirm").value(true));

        postJson(me, "/api/receipts/" + receiptId + "/confirm", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lotsCreated").value(5))
                .andExpect(jsonPath("$.totalLines").value(6))
                .andExpect(jsonPath("$.editedLines").value(3))
                .andExpect(jsonPath("$.aliasesLearned.length()").value(2))
                .andExpect(jsonPath("$.aliasesLearned[0]").value("삼겹살 → 돼지고기"))
                .andExpect(jsonPath("$.aliasesLearned[1]").value("깐마늘 → 마늘"));

        String pantry = body(getAs(me, "/api/pantry"));
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='돼지고기')].totalQty")).containsExactly(600);
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='우유')].totalQty")).containsExactly(1000);
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='계란')].totalQty")).containsExactly(30);
        assertThat(JsonPath.<List<Object>>read(pantry, "$[?(@.ingredientName=='마늘')].lots[0].source"))
                .containsExactly("RECEIPT");

        // 다음 영수증부터는 "삼겹살"이 바로 돼지고기로 연결된다
        getAs(me, "/api/ingredients?q=삼겹살").andExpect(jsonPath("$[0].name").value("돼지고기"));

        postJson(me, "/api/receipts/" + receiptId + "/confirm", "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECEIPT_ALREADY_CONFIRMED"));
        patchJson(me, url(receiptId, lines.get(0)), """
                {"qty":2}""")
                .andExpect(status().isConflict());
    }

    @Test
    void 고칠_것이_남았으면_확정할_수_없다() throws Exception {
        long receiptId = uploadAndParse();
        postJson(me, "/api/receipts/" + receiptId + "/confirm", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RECEIPT_HAS_PROBLEMS"))
                .andExpect(jsonPath("$.detail").value(containsString("2, 4번")));
    }

    @Test
    void 재료와_단위_종류가_다르면_표시하고_빼면_문제가_사라진다() throws Exception {
        long receiptId = uploadAndParse();
        List<Long> lines = lineIds(receiptId);
        patchJson(me, url(receiptId, lines.get(0)), """
                {"qty":300,"unit":"g"}""")
                .andExpect(jsonPath("$.lines[0].problems[0]").value("UNIT_MISMATCH"));
        patchJson(me, url(receiptId, lines.get(0)), """
                {"excluded":true}""")
                .andExpect(jsonPath("$.lines[0].problems.length()").value(0));
    }

    @Test
    void 직접_추가한_줄은_지울_수_있고_읽은_줄은_빼기만_된다() throws Exception {
        long receiptId = uploadAndParse();
        long tofu = ingredientId(me, "두부");
        String res = body(postJson(me, "/api/receipts/" + receiptId + "/lines", """
                {"ingredientId":%d,"qty":1,"unit":"모"}""".formatted(tofu))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[6].userAdded").value(true))
                .andExpect(jsonPath("$.lines[6].lineNo").value(7))
                .andExpect(jsonPath("$.lines[6].suggestion").doesNotExist()));
        long added = ((Number) JsonPath.read(res, "$.lines[6].id")).longValue();

        deleteAs(me, url(receiptId, lineIds(receiptId).get(0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LINE_NOT_DELETABLE"));
        deleteAs(me, url(receiptId, added)).andExpect(status().isNoContent());
        getAs(me, "/api/receipts/" + receiptId).andExpect(jsonPath("$.lines.length()").value(6));
    }

    @Test
    void 형식이_틀린_답은_한_번_더_시도하고_그래도_틀리면_실패_다른_모델로_다시_인식() throws Exception {
        llm.willReturn("영수증을 읽었습니다! 대파 1개...");
        llm.willReturn("{\"items\": ");
        ResultActions upload = uploadReceipt(me, fakeJpeg(), null).andExpect(status().isAccepted());
        long receiptId = longAt(upload, "$.receiptId");
        long jobId = longAt(upload, "$.jobId");
        worker.drain();

        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.outputValid").value(false));
        getAs(me, "/api/receipts/" + receiptId)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.error").value(containsString("형식 오류")));

        long qwen = modelId(FakeLlmClient.VISION_B);
        long newJob = longAt(postJson(me, "/api/receipts/" + receiptId + "/reparse", """
                {"modelId":%d}""".formatted(qwen)).andExpect(status().isAccepted()), "$.jobId");
        worker.drain();

        assertThat(newJob).isNotEqualTo(jobId);
        getAs(me, "/api/receipts/" + receiptId)
                .andExpect(jsonPath("$.status").value("PARSED"))
                .andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_B))
                .andExpect(jsonPath("$.lines.length()").value(6));
        assertThat(llm.calls().get(llm.calls().size() - 1).model()).isEqualTo(FakeLlmClient.VISION_B);
    }

    @Test
    void 다시_해도_소용없는_오류는_바로_실패() throws Exception {
        llm.willThrow(new LlmException("Ollama 404: model not found", false, null));
        long jobId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.jobId");
        worker.drain();
        getAs(me, "/api/jobs/" + jobId)
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.outputValid").doesNotExist());
    }

    @Test
    void 인식_중에는_다시_인식할_수_없다() throws Exception {
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null), "$.receiptId");
        postJson(me, "/api/receipts/" + receiptId + "/reparse", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECEIPT_BUSY"));
        worker.drain();
    }

    @Test
    void 사진이_아니면_400() throws Exception {
        uploadReceipt(me, "hello".getBytes(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE"));
    }

    @Test
    void 다른_가구의_영수증과_작업은_보이지_않는다() throws Exception {
        ResultActions upload = uploadReceipt(me, fakeJpeg(), null);
        long receiptId = longAt(upload, "$.receiptId");
        long jobId = longAt(upload, "$.jobId");
        worker.drain();

        Login stranger = signupAndLogin("남");
        createHousehold(stranger, "남의집");
        getAs(stranger, "/api/receipts/" + receiptId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
        postJson(stranger, "/api/receipts/" + receiptId + "/confirm", "").andExpect(status().isNotFound());
        getAs(stranger, "/api/jobs/" + jobId).andExpect(status().isNotFound());
        getAs(stranger, "/api/receipts").andExpect(jsonPath("$.length()").value(0));
    }

    private long uploadAndParse() throws Exception {
        long receiptId = longAt(uploadReceipt(me, fakeJpeg(), null).andExpect(status().isAccepted()), "$.receiptId");
        worker.drain();
        return receiptId;
    }

    private List<Long> lineIds(long receiptId) throws Exception {
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/receipts/" + receiptId)), "$.lines[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private long modelId(String name) throws Exception {
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/ai/models")), "$[?(@.name=='" + name + "')].id");
        return ids.get(0).longValue();
    }

    private static String url(long receiptId, long lineId) {
        return "/api/receipts/" + receiptId + "/lines/" + lineId;
    }
}
