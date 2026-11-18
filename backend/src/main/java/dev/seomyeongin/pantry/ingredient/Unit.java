package dev.seomyeongin.pantry.ingredient;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import dev.seomyeongin.pantry.common.ApiException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * 입력 단위. 같은 종류(무게 · 부피 · 개수) 안에서만 바꿀 수 있다.
 * 단 · 팩 · 봉지처럼 내용량이 제각각인 단위는 "개"로 본다 (재료마다 환산표가 생기면 바꾼다).
 */
public enum Unit {
    G(UnitType.WEIGHT, "1", "g", Set.of("g", "그램")),
    KG(UnitType.WEIGHT, "1000", "kg", Set.of("kg", "킬로그램")),
    ML(UnitType.VOLUME, "1", "ml", Set.of("ml", "밀리리터")),
    L(UnitType.VOLUME, "1000", "l", Set.of("l", "리터")),
    EA(UnitType.COUNT, "1", "개", Set.of("ea", "개", "단", "팩", "봉지", "모", "알", "통"));

    private final UnitType type;
    private final BigDecimal toBase;
    private final String label;
    private final Set<String> names;

    Unit(UnitType type, String toBase, String label, Set<String> names) {
        this.type = type;
        this.toBase = new BigDecimal(toBase);
        this.label = label;
        this.names = names;
    }

    public UnitType type() {
        return type;
    }

    @JsonValue
    public String label() {
        return label;
    }

    @JsonCreator
    public static Unit from(String raw) {
        String key = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(u -> u.names.contains(key))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("UNKNOWN_UNIT", "알 수 없는 단위예요: " + raw));
    }

    /** qty(이 단위) → 재료 기본 단위 수량. 종류가 다르면 400. */
    public BigDecimal toBase(BigDecimal qty, UnitType ingredientType) {
        if (type != ingredientType) {
            throw ApiException.badRequest("UNIT_MISMATCH",
                    "이 재료는 " + ingredientType.baseUnit().label() + " 단위로 입력해 주세요");
        }
        return qty.multiply(toBase);
    }
}
