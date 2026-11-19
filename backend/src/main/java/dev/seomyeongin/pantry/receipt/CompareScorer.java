package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientNames;
import dev.seomyeongin.pantry.ingredient.Unit;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 모델 비교 채점. 정답은 사용자가 확인하고 확정한 영수증(최종값).
 * 영수증에서 읽은 줄 중 냉장고에 넣은 줄마다: 모델이 그 줄을 찾았는지(원문 이름), 재료를 맞혔는지, 양을 맞혔는지.
 * 양은 기본 단위로 바꿔 비교한다 (1 l = 1000 ml). 사용자가 직접 추가한 줄은 영수증에 없으므로 채점하지 않는다.
 */
final class CompareScorer {
    private CompareScorer() {}

    /** 정답 한 줄 (확정된 영수증의 최종값). */
    record Truth(String rawName, Long ingredientId, BigDecimal qty, String unit) {}

    /** 모델이 읽은 한 줄. */
    record Guess(String rawName, boolean isIngredient, Long ingredientId, BigDecimal qty, String unit) {}

    /**
     * @param accuracy 재료와 양을 모두 맞힌 줄 / 정답 줄
     */
    record Score(int truthLines, int found, int ingredientCorrect, int qtyCorrect, int fullyCorrect, double accuracy) {}

    static Score score(List<Truth> truth, List<Guess> guesses, Map<Long, Ingredient> ingredients) {
        Set<Integer> used = new HashSet<>();
        int found = 0, ing = 0, qty = 0, full = 0;
        for (Truth t : truth) {
            int idx = match(t.rawName(), guesses, used);
            if (idx < 0) continue;
            used.add(idx);
            found++;
            Guess g = guesses.get(idx);
            boolean ingOk = g.isIngredient() && Objects.equals(g.ingredientId(), t.ingredientId());
            boolean qtyOk = sameAmount(t, g, ingredients.get(t.ingredientId()));
            if (ingOk) ing++;
            if (qtyOk) qty++;
            if (ingOk && qtyOk) full++;
        }
        double accuracy = truth.isEmpty() ? 0 : Math.round(1000.0 * full / truth.size()) / 1000.0;
        return new Score(truth.size(), found, ing, qty, full, accuracy);
    }

    /** 원문 이름이 같은 줄, 없으면 한쪽이 다른 쪽을 포함하는 줄 (모델이 이름을 조금 줄여 읽는 경우). */
    private static int match(String rawName, List<Guess> guesses, Set<Integer> used) {
        String key = IngredientNames.normalize(rawName);
        for (int i = 0; i < guesses.size(); i++) {
            if (!used.contains(i) && IngredientNames.normalize(guesses.get(i).rawName()).equals(key)) return i;
        }
        for (int i = 0; i < guesses.size(); i++) {
            String g = IngredientNames.normalize(guesses.get(i).rawName());
            if (!used.contains(i) && !g.isEmpty() && (g.contains(key) || key.contains(g))) return i;
        }
        return -1;
    }

    private static boolean sameAmount(Truth t, Guess g, Ingredient ing) {
        if (t.qty() == null || g.qty() == null) return false;
        if (ing != null) {
            try {
                BigDecimal a = Unit.from(t.unit()).toBase(t.qty(), ing.getUnitType());
                BigDecimal b = Unit.from(g.unit()).toBase(g.qty(), ing.getUnitType());
                return a.compareTo(b) == 0;
            } catch (ApiException e) {
                return false;
            }
        }
        return t.qty().compareTo(g.qty()) == 0 && Objects.equals(t.unit(), g.unit());
    }
}
