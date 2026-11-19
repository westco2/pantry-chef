package dev.seomyeongin.pantry.ai;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.job.AiJobWorker;
import dev.seomyeongin.pantry.support.FakeLlmClient;
import dev.seomyeongin.pantry.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** 모델 결정 순서: 요청 → 가구 설정 → 시스템 기본값. 쓸 수 없는 모델은 다른 모델로 바꾸지 않고 거절. */
class AiModelSelectionTest extends IntegrationTest {

    @Autowired AiJobWorker worker;
    @Autowired FakeLlmClient llm;
    @Autowired ModelCatalog catalog;

    private Login me;

    @BeforeEach
    void setUp() throws Exception {
        llm.reset();
        worker.drain();
        me = signupAndLogin("명인");
        createHousehold(me, "우리집");
    }

    @Test
    void 모델_목록에_이미지_입력_여부와_기본값이_보인다() throws Exception {
        getAs(me, "/api/ai/models")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='%s')].supportsVision".formatted(FakeLlmClient.TEXT_ONLY)).value(false))
                .andExpect(jsonPath("$[?(@.name=='%s')].isDefault".formatted(FakeLlmClient.VISION_A)).value(true))
                .andExpect(jsonPath("$[?(@.name=='%s')].isDefault".formatted(FakeLlmClient.VISION_B)).value(false));
    }

    @Test
    void 설정이_없으면_기본값_가구_설정이_있으면_그_모델_요청에서_고르면_그_모델() throws Exception {
        long a = modelId(FakeLlmClient.VISION_A);
        long b = modelId(FakeLlmClient.VISION_B);

        jobModelOf(uploadReceipt(me, fakeJpeg(), null)).andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_A));

        putJson("""
                {"RECEIPT_PARSE": %d}""".formatted(b))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.models.RECEIPT_PARSE.name").value(FakeLlmClient.VISION_B))
                .andExpect(jsonPath("$.models.RECIPE_GEN").doesNotExist());
        jobModelOf(uploadReceipt(me, fakeJpeg(), null)).andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_B));
        jobModelOf(uploadReceipt(me, fakeJpeg(), a)).andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_A));

        putJson("""
                {"RECEIPT_PARSE": null}""")
                .andExpect(jsonPath("$.models.RECEIPT_PARSE").doesNotExist());
        jobModelOf(uploadReceipt(me, fakeJpeg(), null)).andExpect(jsonPath("$.model").value(FakeLlmClient.VISION_A));
    }

    @Test
    void 이미지를_못_읽는_모델은_영수증에_고를_수_없다() throws Exception {
        long textOnly = modelId(FakeLlmClient.TEXT_ONLY);
        uploadReceipt(me, fakeJpeg(), textOnly)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MODEL_NO_VISION"));
        putJson("""
                {"RECEIPT_PARSE": %d}""".formatted(textOnly))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MODEL_NO_VISION"));
        // 레시피 만들기에는 쓸 수 있다
        putJson("""
                {"RECIPE_GEN": %d}""".formatted(textOnly))
                .andExpect(jsonPath("$.models.RECIPE_GEN.name").value(FakeLlmClient.TEXT_ONLY));
    }

    @Test
    void Ollama에서_사라진_모델은_꺼지고_고르면_거절된다() throws Exception {
        long retired = modelId(FakeLlmClient.RETIRED);
        putJson("""
                {"RECEIPT_PARSE": %d}""".formatted(retired)).andExpect(status().isOk());
        try {
            llm.setRetiredInstalled(false);
            catalog.syncOnStartup(); // 서버 시작 때와 같은 경로 (예전엔 여기서 변경이 저장되지 않았다)

            getAs(me, "/api/ai/models")
                    .andExpect(jsonPath("$[?(@.name=='%s')].enabled".formatted(FakeLlmClient.RETIRED)).value(false));
            // 가구 설정이 꺼진 모델을 가리키면 기본 모델로 몰래 바꾸지 않는다
            uploadReceipt(me, fakeJpeg(), null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MODEL_UNAVAILABLE"));
        } finally {
            llm.setRetiredInstalled(true);
            catalog.sync();
        }
        uploadReceipt(me, fakeJpeg(), null).andExpect(status().isAccepted());
        worker.drain();
    }

    /** 업로드 결과의 작업을 처리하고 작업 조회 결과를 돌려준다. */
    private ResultActions jobModelOf(ResultActions upload) throws Exception {
        long jobId = longAt(upload.andExpect(status().isAccepted()), "$.jobId");
        worker.drain();
        return getAs(me, "/api/jobs/" + jobId);
    }

    private ResultActions putJson(String json) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put("/api/households/me/ai-settings").session(me.session())
                .with(SecurityMockMvcRequestPostProcessors.csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long modelId(String name) throws Exception {
        List<Number> ids = JsonPath.read(body(getAs(me, "/api/ai/models")), "$[?(@.name=='" + name + "')].id");
        return ids.get(0).longValue();
    }
}
