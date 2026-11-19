package dev.seomyeongin.pantry.cook;

import dev.seomyeongin.pantry.ingredient.Unit;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class CookDtos {
    private CookDtos() {}

    /** skipRowIds: 이번에 넣지 않은 레시피 재료 줄. */
    public record CookRequest(@Min(1) @Max(20) Integer servings, List<Long> skipRowIds) {}

    public record TakeView(Long lotId, BigDecimal amount, LocalDate expiresAt, boolean usesUp) {}

    /**
     * @param kind     DEDUCT(뺌) · MANUAL(양을 몰라 안 뺌) · UNKNOWN(사전에 없음) · SKIPPED(사용자가 뺌)
     * @param shortage 냉장고에 없어 빼지 못한 양
     */
    public record StepView(Long rowId, String name, Long ingredientId, String kind, BigDecimal need, Unit unit,
                           BigDecimal shortage, List<TakeView> takes) {}

    public record CookPreview(Long recipeId, String recipeName, int servings, List<StepView> steps) {}

    /** lotsUsedUp: 이번에 다 써서 냉장고에서 사라진 묶음 수. */
    public record CookResult(Long cookLogId, Long recipeId, int servings, int ingredientsDeducted, int lotsUsedUp,
                             List<StepView> steps) {}
}
