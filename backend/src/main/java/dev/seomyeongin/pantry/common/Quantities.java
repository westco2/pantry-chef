package dev.seomyeongin.pantry.common;

import java.math.BigDecimal;

public final class Quantities {

    private Quantities() {}

    /** 1500.000 → 1500, 1.500 → 1.5. 지수 표기(1.5E+3)가 나오지 않게 한다. */
    public static BigDecimal clean(BigDecimal value) {
        if (value == null) return null;
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
