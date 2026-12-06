package dev.seomyeongin.pantry.recommend;

import dev.seomyeongin.pantry.ai.AiModel;
import dev.seomyeongin.pantry.ai.AiTask;
import dev.seomyeongin.pantry.ai.ModelResolver;
import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.job.AiJob;
import dev.seomyeongin.pantry.job.AiJobQueue;
import dev.seomyeongin.pantry.pantry.PantryDtos.PantryItem;
import dev.seomyeongin.pantry.pantry.PantryService;
import dev.seomyeongin.pantry.preference.PreferenceService;
import dev.seomyeongin.pantry.recipe.FeedbackService;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeView;
import dev.seomyeongin.pantry.recipe.RecipeService;
import dev.seomyeongin.pantry.recommend.RecommendDtos.Expiring;
import dev.seomyeongin.pantry.recommend.RecommendDtos.Item;
import dev.seomyeongin.pantry.recommend.RecommendDtos.RecommendResponse;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class RecommendService {

    /** 이 날 수 안에 유통기한이 끝나면 "임박" */
    static final int EXPIRING_DAYS = 3;
    /** 점수를 매길 저장된 레시피 수 (이름마다 최신 하나) */
    private static final int CANDIDATES = 200;
    private static final int ENOUGH = 3;

    private final RecipeService recipes;
    private final FeedbackService feedback;
    private final PantryService pantry;
    private final PreferenceService preferences;
    private final IngredientService ingredients;
    private final ModelResolver modelResolver;
    private final AiJobQueue queue;
    private final ObjectMapper json;

    public RecommendService(RecipeService recipes, FeedbackService feedback, PantryService pantry,
                            PreferenceService preferences, IngredientService ingredients, ModelResolver modelResolver, AiJobQueue queue,
                            ObjectMapper json) {
        this.recipes = recipes;
        this.feedback = feedback;
        this.pantry = pantry;
        this.preferences = preferences;
        this.ingredients = ingredients;
        this.modelResolver = modelResolver;
        this.queue = queue;
        this.json = json;
    }

    /**
     * 저장된 레시피를 냉장고 기준으로 점수 매겨 높은 순. 부족한 필수 재료가 maxMissing개를 넘거나,
     * 가구에서 누구라도 싫어요한 레시피, 가진 재료를 하나도 안 쓰는 레시피는 뺀다.
     * 가구 누구라도 알레르기인 재료가 (없어도 되는 재료 포함) 들어 있으면 뺀다. 기피 재료는 빼지 않고 경고와 감점만 한다.
     */
    @Transactional(readOnly = true)
    public RecommendResponse recommend(Long householdId, int maxMissing, int limit) {
        if (maxMissing < 0 || maxMissing > 10 || limit < 1 || limit > 20) {
            throw ApiException.badRequest("INVALID_RANGE", "maxMissing은 0~10, limit은 1~20이에요");
        }
        Map<Long, Integer> expiringDays = pantry.expiringWithin(householdId, EXPIRING_DAYS);
        Map<Long, Ingredient> expiringIngs = ingredients.getAll(expiringDays.keySet());
        Map<Long, String> expiringNames = new LinkedHashMap<>();
        expiringDays.keySet().forEach(id -> expiringNames.put(id, expiringIngs.get(id).getCanonicalName()));

        Set<Long> disliked = feedback.dislikedByHousehold(householdId);
        Set<Long> liked = feedback.likedByHousehold(householdId);
        List<Scored> candidates = recipes.viewLatest(householdId, CANDIDATES).stream()
                .filter(r -> !disliked.contains(r.id()))
                .map(r -> new Scored(r, RecommendScore.score(r.ingredients(), expiringNames)))
                .filter(c -> c.score().missing() <= maxMissing && c.score().coverage() > 0)
                .toList();
        // 알레르기로 빠진 수는 다른 조건을 통과해 추천될 뻔한 요리만 센다 (어차피 안 나올 요리까지 세면 안내가 소음이 됨)
        int excludedForAllergy = (int) candidates.stream().filter(Scored::hasAllergy).count();
        List<Item> items = candidates.stream().filter(c -> !c.hasAllergy())
                .map(c -> toItem(c.view(), c.score(), liked.contains(c.view().id())))
                .sorted(Comparator.comparingDouble(Item::score).reversed().thenComparing(Item::name))
                .limit(limit)
                .toList();
        List<Expiring> expiring = expiringDays.entrySet().stream()
                .map(e -> new Expiring(e.getKey(), expiringNames.get(e.getKey()), e.getValue()))
                .sorted(Comparator.comparingInt(Expiring::daysLeft).thenComparing(Expiring::name))
                .toList();
        return new RecommendResponse(items, expiring, items.size() < ENOUGH, excludedForAllergy);
    }

    /**
     * 저장된 레시피가 모자랄 때 AI에게 요리 이름만 제안받는다. 냉장고 목록은 등록 시점의 것을 작업에 담아
     * 작업이 언제 돌아도 같은 입력을 쓴다. 고른 요리는 보통의 "요리 이름으로 찾기"로 레시피가 된다.
     */
    @Transactional
    public Long suggestWithAi(Long userId, Long householdId, Long modelId) {
        List<PantryItem> fridge = pantry.list(householdId);
        if (fridge.isEmpty()) throw ApiException.badRequest("PANTRY_EMPTY", "냉장고가 비어 있어요");
        AiModel model = modelResolver.resolve(householdId, AiTask.RECIPE_GEN, modelId);
        List<Map<String, Object>> items = fridge.stream().map(i -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", i.ingredientName());
            m.put("daysLeft", i.daysLeft());
            return m;
        }).toList();
        List<String> known = recipes.list(null).stream().map(r -> r.name()).toList();
        String payload = json.writeValueAsString(Map.of("pantry", items, "exclude", known,
                "allergy", preferences.allergyNames(householdId)));
        return queue.enqueue(householdId, userId, AiJob.Type.RECOMMEND, model.getId(), RecommendPrompt.VERSION, payload)
                .getId();
    }

    /** 알레르기는 선택 재료 줄도 안전 쪽으로 센다. 사전에 연결되지 않은 줄(ingredientId 없음)은 판단할 수 없어 그대로 둔다. */
    private record Scored(RecipeView view, RecommendScore.Result score) {
        boolean hasAllergy() {
            return view.ingredients().stream().anyMatch(l -> !l.allergyOf().isEmpty());
        }
    }

    private static Item toItem(RecipeView r, RecommendScore.Result s, boolean liked) {
        return new Item(r.id(), r.name(), r.cookTimeMin(), r.difficulty(), s.score(), s.coverage(), s.missing(),
                s.missingNames(), s.expiringUsed(), s.unknownNames(), liked, s.avoidWarnings());
    }
}
