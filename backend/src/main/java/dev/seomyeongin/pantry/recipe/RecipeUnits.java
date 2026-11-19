package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.ingredient.UnitType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 레시피 단위. 냉장고 단위(g · kg · ml · l · 개)에 계량 단위(큰술 · 작은술 · 컵)와 "약간"이 더해진다.
 * 계량 단위는 부피로 세는 재료(간장, 식용유)에서만 ml로 바꾼다. 고추장 1큰술처럼 무게로 세는 재료는
 * 무게를 알 수 없으므로 "있는지"만 본다 (밀도를 지어내지 않는다).
 */
final class RecipeUnits {
    private RecipeUnits() {}

    static final String PINCH = "약간";
    static final List<String> ALLOWED = List.of("g", "kg", "ml", "l", "개", "큰술", "작은술", "컵", PINCH);

    private static final Map<String, BigDecimal> SPOON_ML = Map.of(
            "큰술", new BigDecimal("15"), "작은술", new BigDecimal("5"), "컵", new BigDecimal("200"));

    /** 모델이 쓴 단위 → 허용 단위. 모르는 단위면 null. "단" · "모" 같은 개수 단위는 "개"로. */
    static String normalize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim();
        if (ALLOWED.contains(s)) return s;
        try {
            return Unit.from(s).label();
        } catch (ApiException e) {
            return null;
        }
    }

    /** qty(unit) → 재료 기본 단위 수량. 바꿀 수 없으면 null (양은 모르고 있는지만 본다). */
    static BigDecimal toBase(BigDecimal qty, String unit, UnitType type) {
        if (qty == null || unit == null || PINCH.equals(unit)) return null;
        BigDecimal ml = SPOON_ML.get(unit);
        if (ml != null) return type == UnitType.VOLUME ? qty.multiply(ml) : null;
        try {
            Unit u = Unit.from(unit);
            return u.type() == type ? u.toBase(qty, type) : null;
        } catch (ApiException e) {
            return null;
        }
    }
}
