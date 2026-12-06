package dev.seomyeongin.pantry.cook;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.common.Quantities;
import dev.seomyeongin.pantry.cook.CookDtos.CookPreview;
import dev.seomyeongin.pantry.cook.CookDtos.CookResult;
import dev.seomyeongin.pantry.cook.CookDtos.StepView;
import dev.seomyeongin.pantry.cook.CookDtos.TakeView;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.pantry.PantryLot;
import dev.seomyeongin.pantry.pantry.PantryLotRepository;
import dev.seomyeongin.pantry.pantry.PantryService;
import dev.seomyeongin.pantry.recipe.RecipeDtos.IngredientLine;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeView;
import dev.seomyeongin.pantry.recipe.RecipeService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 요리하기: 레시피에 필요한 양을 냉장고 묶음에서 유통기한이 가까운 것부터 뺀다.
 * 두 사람이 같은 묶음을 동시에 쓰면 묶음 version 충돌로 늦은 쪽이 409를 받고, 요리 기록도 함께 취소된다.
 */
@Service
public class CookService {

    private final RecipeService recipes;
    private final PantryService pantry;
    private final PantryLotRepository lots;
    private final CookLogRepository cookLogs;
    private final Clock clock;

    public CookService(RecipeService recipes, PantryService pantry, PantryLotRepository lots,
                       CookLogRepository cookLogs, Clock clock) {
        this.recipes = recipes;
        this.pantry = pantry;
        this.lots = lots;
        this.cookLogs = cookLogs;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CookPreview preview(Long householdId, Long recipeId, Integer servings, List<Long> skip) {
        RecipeView recipe = recipes.view(householdId, recipeId, servings);
        Plan plan = plan(householdId, recipe, skip);
        return new CookPreview(recipe.id(), recipe.name(), recipe.servings(), plan.views());
    }

    @Transactional
    public CookResult cook(Long userId, Long householdId, Long recipeId, Integer servings, List<Long> skip) {
        RecipeView recipe = recipes.view(householdId, recipeId, servings);
        Plan plan = plan(householdId, recipe, skip);
        CookLog log = cookLogs.save(new CookLog(householdId, userId, recipe.id(), recipe.servings(), clock.instant()));
        int deducted = 0;
        int usedUp = 0;
        for (CookPlanner.Step step : plan.steps()) {
            if (!step.takes().isEmpty()) deducted++;
            for (CookPlanner.Take take : step.takes()) {
                pantry.consumeForCook(userId, plan.lots().get(take.lotId()), take.amount(), log.getId());
                if (take.usesUp()) usedUp++;
            }
        }
        lots.flush(); // 동시 수정(version 충돌)을 여기서 드러낸다
        return new CookResult(log.getId(), recipe.id(), recipe.servings(), deducted, usedUp, plan.views());
    }

    /**
     * 요리를 취소한다: 그 요리가 뺀 모든 묶음 수량을 한 트랜잭션에서 되돌리고 요리 기록도 취소 표시.
     * 중간에 한 묶음이라도 충돌하면 전체가 롤백된다.
     */
    @Transactional
    public void cancel(Long userId, Long householdId, Long cookLogId) {
        CookLog log = cookLogs.findByIdAndHouseholdId(cookLogId, householdId)
                .orElseThrow(() -> ApiException.notFound("COOK_LOG_NOT_FOUND", "요리 기록을 찾을 수 없어요"));
        pantry.requireCancelable(log.getCanceledAt(), log.getCookedAt());
        pantry.cancelCookEvents(userId, log.getId());
        log.cancel(userId, clock.instant());
    }

    private record Plan(List<CookPlanner.Step> steps, Map<Long, PantryLot> lots, List<StepView> views) {}

    private Plan plan(Long householdId, RecipeView recipe, List<Long> skip) {
        Set<Long> ingredientIds = recipe.ingredients().stream().map(IngredientLine::ingredientId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<PantryLot> active = pantry.activeLotsFifo(householdId, ingredientIds);
        Map<Long, PantryLot> byId = active.stream().collect(Collectors.toMap(PantryLot::getId, Function.identity()));
        Map<Long, List<CookPlanner.Lot>> fifo = active.stream()
                .map(l -> new CookPlanner.Lot(l.getId(), l.getIngredient().getId(), l.getQtyRemaining(), l.getExpiresAt()))
                .collect(Collectors.groupingBy(CookPlanner.Lot::ingredientId)); // groupingBy는 순서를 지킨다
        List<CookPlanner.Need> needs = recipe.ingredients().stream()
                .map(i -> new CookPlanner.Need(i.id(), i.ingredientName() != null ? i.ingredientName() : i.name(),
                        i.ingredientId(), i.needQty()))
                .toList();
        List<CookPlanner.Step> steps = CookPlanner.plan(needs, fifo, skip == null ? Set.of() : new HashSet<>(skip));
        Map<Long, Unit> units = recipe.ingredients().stream().filter(i -> i.baseUnit() != null)
                .collect(Collectors.toMap(IngredientLine::id, IngredientLine::baseUnit));
        List<StepView> views = steps.stream().map(s -> new StepView(s.rowId(), s.name(), s.ingredientId(),
                s.kind().name(), clean(s.need()), units.get(s.rowId()), clean(s.shortage()),
                s.takes().stream().map(t -> new TakeView(t.lotId(), clean(t.amount()), t.expiresAt(), t.usesUp())).toList()))
                .toList();
        return new Plan(steps, byId, views);
    }

    private static BigDecimal clean(BigDecimal n) {
        return n == null ? null : Quantities.clean(n);
    }
}
