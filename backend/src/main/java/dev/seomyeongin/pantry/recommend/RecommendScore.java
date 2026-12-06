package dev.seomyeongin.pantry.recommend;

import dev.seomyeongin.pantry.recipe.Availability;
import dev.seomyeongin.pantry.recipe.RecipeDtos.IngredientLine;
import dev.seomyeongin.pantry.recipe.RecipeDtos.Warning;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 추천 점수. AI가 아니라 코드로 계산해서 왜 이 순서인지 설명할 수 있고 테스트할 수 있다.
 * <pre>
 * score = 0.6 × 필수 재료 보유율
 *       + 0.3 × (임박 재료 중 이 요리가 쓰는 비율)
 *       − 0.1 × 부족한 필수 재료 수
 *       − 0.1 × 기피 재료 수 (같은 재료는 한 번만)
 * </pre>
 * "있음"만 보유로 센다 (모자람 · 없음은 부족). 없어도 되는 재료는 보유율과 부족 수에서 빼지만,
 * 임박 재료를 쓰는지는 셈한다 (양파가 곧 상하면 양파를 넣는 요리가 낫다).
 * "확인 필요"(재료 사전에 없음)는 있는지 모르므로 보유율과 부족 수 모두에서 빼고 따로 알려 준다.
 * 기피 재료는 요리를 빼지 않고 경고와 감점만 한다 (기피 재료는 빼고 만들 수도 있어서). 없어도 되는 재료의 기피도 센다.
 * 알레르기는 점수가 아니라 추천에서 빼므로 여기서 다루지 않는다 ({@link RecommendService}).
 * 처음에는 부족으로 셌는데, 실제로 돌려 보니 고춧가루 · 후추 같은 양념 때문에 김치찌개가 추천에서 빠졌다.
 */
final class RecommendScore {
    private RecommendScore() {}

    static final double W_COVERAGE = 0.6;
    static final double W_EXPIRING = 0.3;
    static final double W_MISSING = 0.1;
    static final double W_AVOID = 0.1;

    record Result(double score, double coverage, int missing, List<String> missingNames, List<String> expiringUsed,
                  List<String> unknownNames, List<Warning> avoidWarnings) {}

    /** @param expiring 곧 유통기한이 끝나는 재료 id → 이름 */
    static Result score(List<IngredientLine> lines, Map<Long, String> expiring) {
        List<IngredientLine> required = lines.stream()
                .filter(l -> !l.optional() && l.status() != Availability.UNKNOWN).toList();
        List<String> unknownNames = lines.stream().filter(l -> !l.optional() && l.status() == Availability.UNKNOWN)
                .map(IngredientLine::name).toList();
        long have = required.stream().filter(l -> l.status() == Availability.HAVE).count();
        double coverage = required.isEmpty() ? 0 : (double) have / required.size();
        List<String> missingNames = required.stream().filter(l -> l.status() != Availability.HAVE)
                .map(l -> l.ingredientName() != null ? l.ingredientName() : l.name()).toList();

        Set<String> expiringUsed = new LinkedHashSet<>();
        for (IngredientLine l : lines) {
            boolean inFridge = l.status() == Availability.HAVE || l.status() == Availability.SHORT;
            if (inFridge && l.ingredientId() != null && expiring.containsKey(l.ingredientId())) {
                expiringUsed.add(expiring.get(l.ingredientId()));
            }
        }
        double expiringRatio = expiring.isEmpty() ? 0 : (double) expiringUsed.size() / expiring.size();
        List<Warning> avoidWarnings = Warning.of(lines, IngredientLine::avoidOf);
        double score = W_COVERAGE * coverage + W_EXPIRING * expiringRatio - W_MISSING * missingNames.size()
                - W_AVOID * avoidWarnings.size();
        return new Result(round(score), round(coverage), missingNames.size(), missingNames, List.copyOf(expiringUsed),
                unknownNames, avoidWarnings);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
