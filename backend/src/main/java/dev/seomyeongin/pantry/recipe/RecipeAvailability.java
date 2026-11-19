package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.ingredient.Ingredient;
import java.math.BigDecimal;

/** 레시피 재료 한 줄을 냉장고와 비교한다. DB 없이 테스트할 수 있도록 순수 함수로 둔다. */
final class RecipeAvailability {
    private RecipeAvailability() {}

    /**
     * @param need  필요한 양 (기본 단위, 인분 반영). 비교할 수 없으면 null
     * @param have  냉장고에 있는 양 (기본 단위)
     * @param short_ 모자란 양 (기본 단위). 양을 모르면 null
     */
    record Result(Availability status, BigDecimal need, BigDecimal have, BigDecimal short_) {}

    static Result evaluate(BigDecimal qty, String unit, Ingredient ingredient, BigDecimal pantryTotal, BigDecimal scale) {
        if (ingredient == null) return new Result(Availability.UNKNOWN, null, null, null);
        BigDecimal have = pantryTotal == null ? BigDecimal.ZERO : pantryTotal;
        BigDecimal need = RecipeUnits.toBase(qty == null ? null : qty.multiply(scale), unit, ingredient.getUnitType());
        if (need == null) {
            return new Result(have.signum() > 0 ? Availability.HAVE : Availability.MISSING, null, have, null);
        }
        if (have.compareTo(need) >= 0) return new Result(Availability.HAVE, need, have, BigDecimal.ZERO);
        Availability status = have.signum() > 0 ? Availability.SHORT : Availability.MISSING;
        return new Result(status, need, have, need.subtract(have));
    }
}
