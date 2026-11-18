package dev.seomyeongin.pantry.ingredient;

import java.text.Normalizer;
import java.util.Locale;

public final class IngredientNames {
    private IngredientNames() {}

    /** 비교용 이름: 유니코드 정규화(NFKC) → 소문자 → 공백 제거. "대 파" = "대파", "ＣＪ" = "cj". */
    public static String normalize(String name) {
        if (name == null) return "";
        String n = Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return n.replaceAll("\\s+", "");
    }
}
