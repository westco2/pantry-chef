package dev.seomyeongin.pantry.shopping;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.common.Quantities;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientNames;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.recipe.RecipeDtos.IngredientLine;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeView;
import dev.seomyeongin.pantry.recipe.RecipeService;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.AddRequest;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.FromRecipeRequest;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.FromRecipeResponse;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.ItemResponse;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.PatchRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShoppingService {

    private final ShoppingItemRepository items;
    private final IngredientService ingredients;
    private final RecipeService recipes;
    private final Clock clock;

    public ShoppingService(ShoppingItemRepository items, IngredientService ingredients, RecipeService recipes,
                           Clock clock) {
        this.items = items;
        this.ingredients = ingredients;
        this.recipes = recipes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ItemResponse> list(Long householdId) {
        return toResponses(items.findByHouseholdIdOrderByCheckedAscCheckedAtDescIdAsc(householdId));
    }

    @Transactional
    public ItemResponse add(Long userId, Long householdId, AddRequest req) {
        Ingredient ing = req.ingredientId() == null ? null : ingredients.get(req.ingredientId());
        String name = ing != null ? ing.getCanonicalName() : req.name() == null ? "" : req.name().trim();
        if (name.isEmpty()) throw ApiException.badRequest("NAME_REQUIRED", "무엇을 살지 입력해 주세요");
        if (ing != null && req.unit() != null) req.unit().toBase(BigDecimal.ONE, ing.getUnitType()); // 단위 종류 확인
        if ((req.qty() == null) != (req.unit() == null)) {
            throw ApiException.badRequest("QTY_UNIT_PAIR", "수량과 단위를 함께 입력해 주세요");
        }
        ShoppingItem item = addOrMerge(userId, householdId, name, ing, req.qty(), req.unit(), null,
                items.findByHouseholdIdAndCheckedFalse(householdId)).item();
        return toResponses(List.of(item)).get(0);
    }

    /**
     * 레시피에서 모자라거나 없는 재료를 담는다. 모자란 양만큼 (기본 단위). 같은 재료가 이미 목록에 있으면
     * 새 줄을 만들지 않고 양을 더한다. 사전에 연결되지 않은 재료는 있는지 모르므로 담지 않고 알려 준다.
     */
    @Transactional
    public FromRecipeResponse fromRecipe(Long userId, Long householdId, Long recipeId, FromRecipeRequest req) {
        RecipeView recipe = recipes.view(householdId, recipeId, req == null ? null : req.servings());
        boolean includeOptional = req != null && Boolean.TRUE.equals(req.includeOptional());
        List<ShoppingItem> open = items.findByHouseholdIdAndCheckedFalse(householdId);
        Map<Long, Ingredient> ings = ingredients.getAll(recipe.ingredients().stream()
                .map(IngredientLine::ingredientId).filter(Objects::nonNull).collect(Collectors.toSet()));

        int added = 0;
        int merged = 0;
        List<String> skipped = new ArrayList<>();
        List<ShoppingItem> touched = new ArrayList<>();
        for (IngredientLine line : recipe.ingredients()) {
            if (line.optional() && !includeOptional) continue;
            switch (line.status()) {
                case HAVE -> { }
                case UNKNOWN -> skipped.add(line.name());
                case SHORT, MISSING -> {
                    BigDecimal qty = line.shortQty();
                    Unit unit = qty == null ? null : line.baseUnit();
                    Result r = addOrMerge(userId, householdId, line.ingredientName(), ings.get(line.ingredientId()),
                            qty, unit, recipe.id(), open);
                    if (r.merged()) merged++;
                    else added++;
                    touched.add(r.item());
                }
            }
        }
        return new FromRecipeResponse(added, merged, skipped, toResponses(touched));
    }

    @Transactional
    public ItemResponse patch(Long householdId, Long id, PatchRequest req) {
        ShoppingItem item = find(householdId, id);
        if (req.checked() != null) item.setChecked(req.checked(), clock.instant());
        if (req.qty() != null || req.unit() != null) {
            if (req.qty() == null || req.unit() == null) {
                throw ApiException.badRequest("QTY_UNIT_PAIR", "수량과 단위를 함께 입력해 주세요");
            }
            item.setAmount(req.qty(), req.unit().label());
        }
        items.flush();
        return toResponses(List.of(item)).get(0);
    }

    @Transactional
    public void delete(Long householdId, Long id) {
        items.delete(find(householdId, id));
    }

    @Transactional
    public long clearChecked(Long householdId) {
        return items.deleteByHouseholdIdAndCheckedTrue(householdId);
    }

    /** 영수증을 확정하면 산 재료는 장보기 목록에서 체크한다. 체크한 줄 수를 돌려준다. */
    @Transactional
    public int checkBought(Long householdId, Collection<Long> ingredientIds) {
        if (ingredientIds.isEmpty()) return 0;
        List<ShoppingItem> bought = items.findByHouseholdIdAndCheckedFalseAndIngredientIdIn(householdId, ingredientIds);
        bought.forEach(i -> i.setChecked(true, clock.instant()));
        return bought.size();
    }

    private record Result(ShoppingItem item, boolean merged) {}

    /**
     * 같은 재료(사전에 없으면 같은 이름)의 체크 안 한 줄이 있으면 양을 더한다.
     * 단위가 달라도 같은 종류면(kg + g) 기본 단위로 바꿔 더한다. 한쪽이 "양 모름"이면 아는 쪽 양을 쓴다.
     */
    private Result addOrMerge(Long userId, Long householdId, String name, Ingredient ing, BigDecimal qty, Unit unit,
                              Long recipeId, List<ShoppingItem> open) {
        String key = IngredientNames.normalize(name);
        ShoppingItem existing = open.stream()
                .filter(i -> ing != null ? ing.getId().equals(i.getIngredientId())
                        : i.getIngredientId() == null && IngredientNames.normalize(i.getName()).equals(key))
                .findFirst().orElse(null);
        if (existing != null) {
            BigDecimal sum = sum(existing, qty, unit, ing);
            if (sum != null || existing.getQty() == null || qty == null) {
                if (sum != null) existing.setAmount(sum, ing != null ? ing.getUnitType().baseUnit().label() : unit.label());
                else if (existing.getQty() == null && qty != null) existing.setAmount(qty, unit.label());
                return new Result(existing, true);
            }
            // 단위 종류가 달라 더할 수 없으면 따로 둔다
        }
        ShoppingItem created = items.save(new ShoppingItem(householdId, userId, name, ing == null ? null : ing.getId(),
                qty, unit == null ? null : unit.label(), recipeId, clock.instant()));
        open.add(created);
        return new Result(created, false);
    }

    /** 둘 다 양이 있고 더할 수 있으면 합계 (재료가 있으면 기본 단위). 아니면 null. */
    private static BigDecimal sum(ShoppingItem existing, BigDecimal qty, Unit unit, Ingredient ing) {
        if (existing.getQty() == null || qty == null) return null;
        try {
            Unit existingUnit = Unit.from(existing.getUnit());
            if (ing != null) {
                return existingUnit.toBase(existing.getQty(), ing.getUnitType()).add(unit.toBase(qty, ing.getUnitType()));
            }
            return existingUnit == unit ? existing.getQty().add(qty) : null;
        } catch (ApiException e) {
            return null;
        }
    }

    private ShoppingItem find(Long householdId, Long id) {
        return items.findByIdAndHouseholdId(id, householdId)
                .orElseThrow(() -> ApiException.notFound("SHOPPING_ITEM_NOT_FOUND", "장보기 목록에서 찾을 수 없어요"));
    }

    private List<ItemResponse> toResponses(List<ShoppingItem> list) {
        Set<Long> recipeIds = list.stream().map(ShoppingItem::getSourceRecipeId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // Map.of()는 get(null)에서 예외를 던지므로 HashMap (레시피 없이 담은 줄은 sourceRecipeId가 null)
        Map<Long, String> recipeNames = new java.util.HashMap<>(recipeIds.isEmpty() ? Map.of() : recipes.namesOf(recipeIds));
        return list.stream().map(i -> new ItemResponse(i.getId(), i.getName(), i.getIngredientId(),
                i.getQty() == null ? null : Quantities.clean(i.getQty()), i.getUnit(), i.getSourceRecipeId(),
                recipeNames.get(i.getSourceRecipeId()), i.isChecked(), i.getCreatedAt())).toList();
    }
}
