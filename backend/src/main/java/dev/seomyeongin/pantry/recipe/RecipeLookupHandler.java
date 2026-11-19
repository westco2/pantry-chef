package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.ai.LlmClient;
import dev.seomyeongin.pantry.ai.LlmClient.LlmRequest;
import dev.seomyeongin.pantry.ai.LlmClient.LlmResponse;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobHandler;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 요리 이름 → 레시피 작업. 모델 호출은 트랜잭션 밖, 저장은 짧은 트랜잭션. */
@Component
class RecipeLookupHandler implements AiJobHandler {

    private static final Set<String> DIFFICULTIES = Set.of("쉬움", "보통", "어려움");
    private static final Set<String> NOT_INGREDIENTS = Set.of("물", "얼음", "정수물");
    private static final int MAX_STEPS = 12;

    private final RecipeRepository recipes;
    private final LlmClient llm;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;

    RecipeLookupHandler(RecipeRepository recipes, LlmClient llm, AiModelRepository models,
                        IngredientService ingredients, TransactionTemplate tx, ObjectMapper json, Clock clock) {
        this.recipes = recipes;
        this.llm = llm;
        this.models = models;
        this.ingredients = ingredients;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public AiJob.Type type() {
        return AiJob.Type.RECIPE_LOOKUP;
    }

    static String payload(ObjectMapper json, String dishName, String dishKey) {
        return json.writeValueAsString(Map.of("dishName", dishName, "dishKey", dishKey));
    }

    @Override
    public Outcome handle(AiJob job) {
        JsonNode payload = json.readTree(job.getPayload());
        String dishName = payload.get("dishName").asString();
        String dishKey = payload.get("dishKey").asString();
        String model = models.findById(job.getModelId()).orElseThrow().getName();

        LlmResponse res = llm.chat(new LlmRequest(model, RecipePrompt.SYSTEM, RecipePrompt.user(dishName), List.of(),
                RecipePrompt.SCHEMA));
        RecipePrompt.Parsed parsed = parse(res.content());
        if (!Boolean.TRUE.equals(parsed.isDish())) {
            throw new JobRejectedException("‘" + dishName + "’은(는) 요리 이름으로 보기 어려워요");
        }
        List<String> steps = parsed.steps().stream().filter(s -> s != null && !s.isBlank()).map(String::trim)
                .limit(MAX_STEPS).toList();
        if (steps.isEmpty()) throw new InvalidOutputException("steps가 비어 있음", null);

        String summary = tx.execute(s -> {
            Recipe recipe = new Recipe(nameOr(parsed.name(), dishName), dishKey, servingsOf(parsed.servings()),
                    positiveOrNull(parsed.cookTimeMin()),
                    DIFFICULTIES.contains(parsed.difficulty()) ? parsed.difficulty() : null,
                    json.writeValueAsString(steps), Recipe.Source.AI, job.getModelId(), clock.instant());
            int matched = 0;
            for (RecipePrompt.Item item : parsed.ingredients()) {
                if (item == null || item.name() == null || item.name().isBlank()) continue;
                String name = item.name().trim();
                if (NOT_INGREDIENTS.contains(name)) continue;
                String unit = RecipeUnits.normalize(item.unit());
                BigDecimal qty = item.qty() != null && item.qty().signum() > 0 && !RecipeUnits.PINCH.equals(unit)
                        ? item.qty() : null;
                Long ingredientId = ingredients.findByName(name).map(i -> i.getId()).orElse(null);
                if (ingredientId != null) matched++;
                recipe.addIngredient(new RecipeIngredient(name, ingredientId, qty, unit,
                        Boolean.TRUE.equals(item.optional())));
            }
            if (recipe.getIngredients().isEmpty()) throw new InvalidOutputException("ingredients가 비어 있음", null);
            recipes.save(recipe);
            return json.writeValueAsString(Map.of("recipeId", recipe.getId(),
                    "ingredients", recipe.getIngredients().size(), "matchedIngredients", matched,
                    "loadMs", res.loadMs()));
        });
        return new Outcome(summary, res.processMs());
    }

    @Override
    public void onFailed(AiJob job, String error) {
        // 레시피는 성공해야만 생기므로 정리할 것이 없다. 앱은 작업 상태(FAILED)와 error를 보여 준다.
    }

    private RecipePrompt.Parsed parse(String content) {
        try {
            RecipePrompt.Parsed parsed = json.readValue(content, RecipePrompt.Parsed.class);
            if (parsed == null || parsed.ingredients() == null || parsed.steps() == null) {
                if (parsed != null && Boolean.FALSE.equals(parsed.isDish())) {
                    return new RecipePrompt.Parsed(false, null, null, null, null, List.of(), List.of());
                }
                throw new InvalidOutputException("ingredients · steps가 없음", null);
            }
            return parsed;
        } catch (JacksonException e) {
            throw new InvalidOutputException(e.getOriginalMessage(), e);
        }
    }

    private static String nameOr(String name, String fallback) {
        String n = name == null || name.isBlank() ? fallback : name.trim();
        return n.length() > 100 ? n.substring(0, 100) : n;
    }

    private static int servingsOf(Integer s) {
        return s != null && s > 0 && s <= 20 ? s : RecipePrompt.DEFAULT_SERVINGS;
    }

    private static Integer positiveOrNull(Integer n) {
        return n != null && n > 0 ? n : null;
    }
}
