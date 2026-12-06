package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.ai.AiModel;
import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.ai.AiTask;
import dev.seomyeongin.pantry.ai.ModelResolver;
import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientAlias;
import dev.seomyeongin.pantry.ingredient.IngredientNames;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobQueue;
import dev.seomyeongin.pantry.pantry.PantryService;
import dev.seomyeongin.pantry.preference.PreferenceDtos.HouseholdPreferences;
import dev.seomyeongin.pantry.preference.PreferenceService;
import dev.seomyeongin.pantry.recipe.RecipeDtos.IngredientLine;
import dev.seomyeongin.pantry.recipe.RecipeDtos.LookupResponse;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeSummary;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeView;
import dev.seomyeongin.pantry.recipe.RecipeDtos.Summary;
import dev.seomyeongin.pantry.recipe.RecipeDtos.Warning;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
public class RecipeService {

    private static final int MAX_SERVINGS = 20;

    private final RecipeRepository recipes;
    private final AiJobQueue queue;
    private final ModelResolver modelResolver;
    private final AiModelRepository models;
    private final IngredientService ingredients;
    private final PantryService pantry;
    private final PreferenceService preferences;
    private final ObjectMapper json;

    public RecipeService(RecipeRepository recipes, AiJobQueue queue, ModelResolver modelResolver,
                         AiModelRepository models, IngredientService ingredients, PantryService pantry,
                         PreferenceService preferences, ObjectMapper json) {
        this.recipes = recipes;
        this.queue = queue;
        this.modelResolver = modelResolver;
        this.models = models;
        this.ingredients = ingredients;
        this.pantry = pantry;
        this.preferences = preferences;
        this.json = json;
    }

    /**
     * 요리 이름으로 찾기. 저장된 레시피가 있으면 바로, 없으면 AI 작업을 큐에 넣는다.
     * 같은 요리를 두 사람이 동시에 찾으면 작업은 하나만 만들고 같은 jobId를 돌려준다 (advisory lock으로 순서를 세움).
     */
    @Transactional
    public LookupResponse lookup(Long userId, Long householdId, String dishName, Long modelId, boolean regenerate) {
        String name = dishName.strip().replaceAll("\\s+", " ");
        String key = IngredientNames.normalize(name);
        if (key.isEmpty()) throw ApiException.badRequest("DISH_NAME_REQUIRED", "요리 이름을 입력해 주세요");
        if (!regenerate) {
            var saved = recipes.findFirstByNameNormalizedOrderByCreatedAtDescIdDesc(key);
            if (saved.isPresent()) return new LookupResponse(saved.get().getId(), null);
        }
        AiModel model = modelResolver.resolve(householdId, AiTask.RECIPE_GEN, modelId);
        queue.lockKey("recipe-lookup:" + key);
        var inFlight = queue.findInFlight(AiJob.Type.RECIPE_LOOKUP, "dishKey", key);
        if (inFlight.isPresent()) return new LookupResponse(null, inFlight.get());
        AiJob job = queue.enqueue(householdId, userId, AiJob.Type.RECIPE_LOOKUP, model.getId(), RecipePrompt.VERSION,
                RecipeLookupHandler.payload(json, name, key));
        return new LookupResponse(null, job.getId());
    }

    @Transactional(readOnly = true)
    public List<RecipeSummary> list(String q) {
        String key = q == null ? "" : IngredientNames.normalize(q);
        String pattern = "%" + key.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Map<Long, String> modelNames = models.findAll().stream()
                .collect(Collectors.toMap(AiModel::getId, AiModel::getName));
        return recipes.findLatestPerName(pattern, 30).stream()
                .map(r -> new RecipeSummary(r.getId(), r.getName(), r.getServings(), r.getCookTimeMin(),
                        r.getDifficulty(), modelNames.get(r.getModelId()), r.getCreatedAt()))
                .toList();
    }

    /** 이 가구의 냉장고 기준으로 재료마다 있음 · 모자람 · 없음을 붙인다. */
    @Transactional(readOnly = true)
    public RecipeView view(Long householdId, Long recipeId, Integer servings) {
        return toView(find(recipeId), householdId, servings);
    }

    /**
     * 추천 후보: 이름마다 최신 레시피를 원래 인분 그대로 냉장고와 비교한다.
     * 냉장고 합계와 재료 사전은 한 번만 읽는다 (레시피마다 읽지 않게).
     */
    @Transactional(readOnly = true)
    public List<RecipeView> viewLatest(Long householdId, int limit) {
        List<Recipe> list = recipes.findLatestPerName("%", limit);
        Map<Long, BigDecimal> totals = pantry.totalsByIngredient(householdId);
        Map<Long, Ingredient> ings = ingredients.getAll(list.stream().flatMap(r -> r.getIngredients().stream())
                .map(RecipeIngredient::getIngredientId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<Long, String> modelNames = models.findAll().stream().collect(Collectors.toMap(AiModel::getId, AiModel::getName));
        HouseholdPreferences prefs = preferences.ofHousehold(householdId);
        return list.stream().map(r -> toView(r, r.getServings(), totals, ings, prefs, modelNames.get(r.getModelId())))
                .toList();
    }

    /** "확인 필요" 재료를 사전의 재료와 연결한다. 이름이 사전에 없었다면 별칭으로 배워 다음 레시피부터 바로 연결. */
    @Transactional
    public RecipeView link(Long householdId, Long recipeId, Long rowId, Long ingredientId, Integer servings) {
        Recipe recipe = find(recipeId);
        RecipeIngredient row = recipe.getIngredients().stream().filter(i -> i.getId().equals(rowId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("RECIPE_INGREDIENT_NOT_FOUND", "재료 줄을 찾을 수 없어요"));
        Ingredient ing = ingredients.get(ingredientId);
        row.linkIngredient(ing.getId());
        if (ingredients.findByName(row.getName()).isEmpty()) {
            ingredients.addAlias(ing.getId(), row.getName(), IngredientAlias.Source.USER);
        }
        return toView(recipe, householdId, servings);
    }

    private RecipeView toView(Recipe r, Long householdId, Integer requestedServings) {
        int servings = requestedServings == null ? r.getServings() : requestedServings;
        if (servings < 1 || servings > MAX_SERVINGS) {
            throw ApiException.badRequest("INVALID_SERVINGS", "1~" + MAX_SERVINGS + "인분으로 골라 주세요");
        }
        Map<Long, BigDecimal> totals = pantry.totalsByIngredient(householdId);
        Map<Long, Ingredient> ings = ingredients.getAll(r.getIngredients().stream()
                .map(RecipeIngredient::getIngredientId).filter(Objects::nonNull).collect(Collectors.toSet()));
        String model = r.getModelId() == null ? null : models.findById(r.getModelId()).map(AiModel::getName).orElse(null);
        return toView(r, servings, totals, ings, preferences.ofHousehold(householdId), model);
    }

    private RecipeView toView(Recipe r, int servings, Map<Long, BigDecimal> totals, Map<Long, Ingredient> ings,
                              HouseholdPreferences prefs, String model) {
        BigDecimal scale = BigDecimal.valueOf(servings).divide(BigDecimal.valueOf(r.getServings()), 6, RoundingMode.HALF_UP);

        List<IngredientLine> lines = r.getIngredients().stream().map(ri -> {
            Ingredient ing = ings.get(ri.getIngredientId());
            var a = RecipeAvailability.evaluate(ri.getQty(), ri.getUnit(), ing,
                    ing == null ? null : totals.get(ing.getId()), scale);
            BigDecimal scaledQty = ri.getQty() == null ? null : clean(ri.getQty().multiply(scale));
            return new IngredientLine(ri.getId(), ri.getName(), scaledQty, ri.getUnit(), ri.isOptional(),
                    ri.getIngredientId(), ing == null ? null : ing.getCanonicalName(),
                    ing == null ? null : ing.getUnitType().baseUnit(), a.status(), clean(a.need()), clean(a.have()),
                    clean(a.short_()), prefs.allergyOf(ri.getIngredientId()), prefs.avoidOf(ri.getIngredientId()));
        }).toList();

        Summary summary = new Summary(count(lines, Availability.HAVE), count(lines, Availability.SHORT),
                count(lines, Availability.MISSING), count(lines, Availability.UNKNOWN));
        List<String> steps = json.readValue(r.getSteps(), new TypeReference<List<String>>() {});
        return new RecipeView(r.getId(), r.getName(), servings, r.getServings(), r.getCookTimeMin(), r.getDifficulty(),
                model, r.getCreatedAt(), lines, steps, summary, Warning.of(lines, IngredientLine::allergyOf));
    }

    /** 다른 기능(장보기)에서 레시피 이름만 필요할 때. */
    @Transactional(readOnly = true)
    public Map<Long, String> namesOf(java.util.Collection<Long> ids) {
        return recipes.findAllById(ids).stream().collect(Collectors.toMap(Recipe::getId, Recipe::getName));
    }

    Recipe find(Long id) {
        return recipes.findById(id).orElseThrow(() -> ApiException.notFound("RECIPE_NOT_FOUND", "레시피를 찾을 수 없어요"));
    }

    private static int count(List<IngredientLine> lines, Availability status) {
        return (int) lines.stream().filter(l -> l.status() == status).count();
    }

    /** 0.500000 → 0.5. 화면에 보일 양은 소수 둘째 자리까지. */
    private static BigDecimal clean(BigDecimal n) {
        if (n == null) return null;
        BigDecimal r = n.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return r.scale() < 0 ? r.setScale(0) : r;
    }
}
