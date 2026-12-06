package dev.seomyeongin.pantry.recommend;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.ai.LlmClient;
import dev.seomyeongin.pantry.ai.LlmClient.LlmRequest;
import dev.seomyeongin.pantry.ai.LlmClient.LlmResponse;
import dev.seomyeongin.pantry.ingredient.IngredientNames;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobHandler;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** AI 요리 제안. 결과는 작업 결과(ai_job.result)에만 남고 레시피는 만들지 않는다. */
@Component
class RecommendHandler implements AiJobHandler {

    private static final int MAX_DISHES = 5;

    private final LlmClient llm;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final ObjectMapper json;

    RecommendHandler(LlmClient llm, AiModelRepository models, IngredientService ingredients, ObjectMapper json) {
        this.llm = llm;
        this.models = models;
        this.ingredients = ingredients;
        this.json = json;
    }

    @Override
    public AiJob.Type type() {
        return AiJob.Type.RECOMMEND;
    }

    @Override
    public Outcome handle(AiJob job) {
        JsonNode payload = json.readTree(job.getPayload());
        List<String> lines = new ArrayList<>();
        for (JsonNode item : payload.get("pantry")) {
            JsonNode days = item.get("daysLeft");
            lines.add("- " + item.get("name").asString()
                    + (days == null || days.isNull() ? "" : " (D-" + days.asInt() + ")"));
        }
        List<String> exclude = new ArrayList<>();
        payload.get("exclude").forEach(n -> exclude.add(n.asString()));
        // v1 때 등록된 작업에는 allergy가 없다
        List<String> allergy = new ArrayList<>();
        if (payload.has("allergy")) payload.get("allergy").forEach(n -> allergy.add(n.asString()));
        String model = models.findById(job.getModelId()).orElseThrow().getName();

        LlmResponse res = llm.chat(new LlmRequest(model, RecommendPrompt.SYSTEM,
                RecommendPrompt.user(String.join("\n", lines), exclude.isEmpty() ? "없음" : String.join(", ", exclude), String.join(", ", allergy)),
                List.of(), RecommendPrompt.SCHEMA));
        RecommendPrompt.Parsed parsed;
        try {
            parsed = json.readValue(res.content(), RecommendPrompt.Parsed.class);
        } catch (JacksonException e) {
            throw new InvalidOutputException(e.getOriginalMessage(), e);
        }
        if (parsed == null || parsed.dishes() == null) throw new InvalidOutputException("dishes가 없음", null);
        // 프롬프트로 부탁해도 모델이 어길 수 있어서, 쓰는 재료에 알레르기 재료가 있으면 코드가 한 번 더 뺀다
        Set<String> forbidden = forbiddenKeys(allergy);
        List<Map<String, Object>> dishes = parsed.dishes().stream()
                .filter(d -> d != null && d.name() != null && !d.name().isBlank())
                .filter(d -> d.uses() == null || d.uses().stream().noneMatch(u -> isForbidden(u, forbidden)))
                .limit(MAX_DISHES)
                .map(d -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", d.name().trim());
                    m.put("reason", d.reason() == null ? "" : d.reason().trim());
                    m.put("uses", d.uses() == null ? List.of() : d.uses().stream().filter(u -> u != null && !u.isBlank())
                            .map(String::trim).collect(Collectors.toList()));
                    return m;
                })
                .toList();
        if (dishes.isEmpty()) throw new InvalidOutputException("제안한 요리가 없음", null);
        return new Outcome(json.writeValueAsString(Map.of("dishes", dishes)), res.processMs());
    }

    /** 알레르기 재료의 비교용 이름 + 사전 재료 id. 사전의 별칭으로 적힌 이름(달걀 ↔ 계란)도 같은 재료로 본다. */
    private Set<String> forbiddenKeys(List<String> allergyNames) {
        Set<String> keys = new java.util.HashSet<>();
        for (String name : allergyNames) {
            keys.add(IngredientNames.normalize(name));
            ingredients.findByName(name).ifPresent(i -> keys.add("#" + i.getId()));
        }
        return keys;
    }

    private boolean isForbidden(String use, Set<String> forbidden) {
        if (use == null || forbidden.isEmpty()) return false;
        if (forbidden.contains(IngredientNames.normalize(use))) return true;
        return ingredients.findByName(use).map(i -> forbidden.contains("#" + i.getId())).orElse(false);
    }

    @Override
    public void onFailed(AiJob job, String error) {
        // 남길 것이 없다
    }
}
