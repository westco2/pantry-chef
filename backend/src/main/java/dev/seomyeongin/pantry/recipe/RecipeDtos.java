package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.ingredient.Unit;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class RecipeDtos {
    private RecipeDtos() {}

    /** regenerate=true면 저장된 레시피가 있어도 새로 만든다 (다른 모델로 비교할 때). */
    public record LookupRequest(@NotBlank @Size(max = 50) String dishName, Long modelId, Boolean regenerate) {}

    /** 저장된 레시피가 있으면 recipeId(200), 만들어야 하면 jobId(202). 작업 결과에 recipeId가 들어간다. */
    public record LookupResponse(Long recipeId, Long jobId) {}

    public record RecipeSummary(Long id, String name, int servings, Integer cookTimeMin, String difficulty,
                                String model, Instant createdAt) {}

    /**
     * @param status    HAVE(있음) · SHORT(모자람) · MISSING(없음) · UNKNOWN(사전에 없어 판단 못 함)
     * @param needQty   필요한 양 (baseUnit, 인분 반영). 계량 단위를 바꿀 수 없으면 null
     * @param haveQty   냉장고에 있는 양 (baseUnit)
     * @param shortQty  모자란 양 (baseUnit)
     */
    public record IngredientLine(Long id, String name, BigDecimal qty, String unit, boolean optional,
                                 Long ingredientId, String ingredientName, Unit baseUnit,
                                 Availability status, BigDecimal needQty, BigDecimal haveQty,
                                 BigDecimal shortQty) {}

    public record Summary(int have, int shortage, int missing, int unknown) {}

    /** servings는 요청한 인분, baseServings는 레시피 원래 인분. 재료 양은 요청한 인분 기준. */
    public record RecipeView(Long id, String name, int servings, int baseServings, Integer cookTimeMin,
                             String difficulty, String model, Instant createdAt, List<IngredientLine> ingredients,
                             List<String> steps, Summary summary) {}

    public record LinkRequest(@NotNull Long ingredientId) {}
}
