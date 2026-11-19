package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.ai.LlmClient;
import dev.seomyeongin.pantry.ai.LlmClient.LlmRequest;
import dev.seomyeongin.pantry.ai.LlmClient.LlmResponse;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobHandler;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 모델 비교: 확정된 영수증 사진을 다른 모델로 다시 읽는다. 영수증과 냉장고는 바꾸지 않고
 * 읽은 결과만 작업 결과에 남긴다. 채점은 조회할 때 {@link CompareScorer}로 한다.
 */
@Component
class ReceiptCompareHandler implements AiJobHandler {

    private final ReceiptRepository receipts;
    private final ReceiptImageStore images;
    private final LlmClient llm;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final ObjectMapper json;
    private final Clock clock;

    ReceiptCompareHandler(ReceiptRepository receipts, ReceiptImageStore images, LlmClient llm,
                          AiModelRepository models, IngredientService ingredients, ObjectMapper json, Clock clock) {
        this.receipts = receipts;
        this.images = images;
        this.llm = llm;
        this.models = models;
        this.ingredients = ingredients;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public AiJob.Type type() {
        return AiJob.Type.RECEIPT_COMPARE;
    }

    @Override
    public Outcome handle(AiJob job) {
        long receiptId = json.readTree(job.getPayload()).get("receiptId").asLong();
        String imagePath = receipts.findById(receiptId).orElseThrow().getImagePath();
        String model = models.findById(job.getModelId()).orElseThrow().getName();

        LlmResponse res = llm.chat(new LlmRequest(model, ReceiptPrompt.SYSTEM, ReceiptPrompt.USER,
                List.of(images.read(imagePath)), ReceiptPrompt.SCHEMA));
        ReceiptPrompt.Parsed parsed = ReceiptPrompt.parse(json, res.content());
        var result = new ReceiptSuggester(ingredients::findByName).suggest(parsed, LocalDate.now(clock));
        List<Map<String, Object>> lines = result.lines().stream().map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("rawName", l.getRawName());
            m.put("isIngredient", Boolean.TRUE.equals(l.getAiIsIngredient()));
            m.put("ingredientId", l.getAiIngredientId());
            m.put("qty", l.getAiQty());
            m.put("unit", l.getAiUnit());
            return m;
        }).toList();
        return new Outcome(json.writeValueAsString(Map.of("receiptId", receiptId, "lines", lines,
                "loadMs", res.loadMs())), res.processMs());
    }

    @Override
    public void onFailed(AiJob job, String error) {
        // 비교 결과가 없는 것으로 보인다
    }
}
