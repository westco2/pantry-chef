package dev.seomyeongin.pantry.recommend;

import dev.seomyeongin.pantry.recipe.RecipeDtos.Warning;
import java.util.List;

public final class RecommendDtos {
    private RecommendDtos() {}

    /**
     * @param missingNames  사야 하거나 확인이 필요한 필수 재료
     * @param expiringUsed  이 요리가 쓰는 임박 재료
     * @param unknownNames  재료 사전에 없어 있는지 모르는 재료 (점수에 넣지 않음)
     * @param avoidWarnings 가구 누군가가 기피하는 재료와 그 사람 (알레르기는 추천에서 빼므로 여기 없음). 점수를 깎음
     */
    public record Item(Long recipeId, String name, Integer cookTimeMin, String difficulty, double score,
                       double coverage, int missing, List<String> missingNames, List<String> expiringUsed,
                       List<String> unknownNames, boolean liked, List<Warning> avoidWarnings) {}

    public record Expiring(Long ingredientId, String name, int daysLeft) {}

    /**
     * @param needMore 조건에 맞는 저장된 레시피가 적어 AI 제안을 받아 보면 좋은지
     * @param excludedForAllergy 가구 누군가의 알레르기 재료가 들어 있어 추천에서 뺀 요리 수
     */
    public record RecommendResponse(List<Item> items, List<Expiring> expiringSoon, boolean needMore,
                                    int excludedForAllergy) {}

    public record AiRequest(Long modelId) {}

    public record AiResponse(Long jobId) {}
}
