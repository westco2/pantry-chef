package dev.seomyeongin.pantry.shopping;

import dev.seomyeongin.pantry.ingredient.Unit;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ShoppingDtos {
    private ShoppingDtos() {}

    /** 재료 사전의 재료(ingredientId)나 이름(name) 중 하나는 있어야 한다. 양은 비워도 된다. */
    public record AddRequest(Long ingredientId, @Size(max = 80) String name, @Positive BigDecimal qty, Unit unit) {}

    public record PatchRequest(Boolean checked, @Positive BigDecimal qty, Unit unit) {}

    /** 기본: 레시피 인분 그대로, 없어도 되는 재료는 빼고. */
    public record FromRecipeRequest(@Min(1) @Max(20) Integer servings, Boolean includeOptional) {}

    public record ItemResponse(Long id, String name, Long ingredientId, BigDecimal qty, String unit,
                               Long sourceRecipeId, String sourceRecipeName, boolean checked, Instant createdAt) {}

    /**
     * @param added          새로 생긴 줄
     * @param merged         이미 있던 줄에 양을 더함
     * @param skippedUnknown 재료 사전에 연결되지 않아 담지 않은 재료 이름 (레시피에서 먼저 연결해야 함)
     */
    public record FromRecipeResponse(int added, int merged, List<String> skippedUnknown, List<ItemResponse> items) {}
}
