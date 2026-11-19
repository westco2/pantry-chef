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
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 영수증 인식 작업. ① 상태를 PARSING으로(짧은 트랜잭션) ② 모델 호출(트랜잭션 밖, 수십 초)
 * ③ 품목 저장(짧은 트랜잭션). 모델을 기다리는 동안 DB 연결을 잡고 있지 않는다.
 */
@Component
class ReceiptParseHandler implements AiJobHandler {

    private final ReceiptRepository receipts;
    private final ReceiptImageStore images;
    private final LlmClient llm;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;

    ReceiptParseHandler(ReceiptRepository receipts, ReceiptImageStore images, LlmClient llm,
                        AiModelRepository models, IngredientService ingredients, TransactionTemplate tx,
                        ObjectMapper json, Clock clock) {
        this.receipts = receipts;
        this.images = images;
        this.llm = llm;
        this.models = models;
        this.ingredients = ingredients;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public AiJob.Type type() {
        return AiJob.Type.RECEIPT_PARSE;
    }

    static String payload(ObjectMapper json, Long receiptId) {
        return json.writeValueAsString(Map.of("receiptId", receiptId));
    }

    @Override
    public Outcome handle(AiJob job) {
        long receiptId = receiptIdOf(job);
        String imagePath = tx.execute(s -> {
            Receipt r = receipts.findById(receiptId).orElseThrow();
            r.markParsing();
            return r.getImagePath();
        });
        String model = models.findById(job.getModelId()).orElseThrow().getName();

        LlmResponse res = llm.chat(new LlmRequest(model, ReceiptPrompt.SYSTEM, ReceiptPrompt.USER,
                List.of(images.read(imagePath)), ReceiptPrompt.SCHEMA));
        ReceiptPrompt.Parsed parsed = parse(res.content());

        String summary = tx.execute(s -> {
            Receipt r = receipts.findById(receiptId).orElseThrow();
            r.clearLines();
            receipts.flush(); // 이전 시도의 품목을 먼저 지운다 (line_no 유일 조건)
            var result = new ReceiptSuggester(ingredients::findByName).suggest(parsed, LocalDate.now(clock));
            r.applyParse(result.storeName(), result.purchasedAt(), result.totalAmount(), result.lines(),
                    res.processMs());
            long ingredientLines = result.lines().stream().filter(l -> !l.isExcluded()).count();
            long matched = result.lines().stream().filter(l -> l.getAiIngredientId() != null).count();
            return json.writeValueAsString(Map.of("receiptId", receiptId, "lines", result.lines().size(),
                    "ingredientLines", ingredientLines, "matchedIngredients", matched, "loadMs", res.loadMs()));
        });
        return new Outcome(summary, res.processMs());
    }

    @Override
    public void onFailed(AiJob job, String error) {
        tx.executeWithoutResult(s -> receipts.findById(receiptIdOf(job)).ifPresent(Receipt::markFailed));
    }

    private ReceiptPrompt.Parsed parse(String content) {
        try {
            ReceiptPrompt.Parsed parsed = json.readValue(content, ReceiptPrompt.Parsed.class);
            if (parsed == null || parsed.items() == null) {
                throw new InvalidOutputException("items가 없음", null);
            }
            return parsed;
        } catch (JacksonException e) {
            throw new InvalidOutputException(e.getOriginalMessage(), e);
        }
    }

    private long receiptIdOf(AiJob job) {
        return json.readTree(job.getPayload()).get("receiptId").asLong();
    }
}
