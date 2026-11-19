package dev.seomyeongin.pantry.recommend;

import java.util.List;

public final class RecommendDtos {
    private RecommendDtos() {}

    /**
     * @param missingNames  사야 하거나 확인이 필요한 필수 재료
     * @param expiringUsed  이 요리가 쓰는 임박 재료
     * @param unknownNames  재료 사전에 없어 있는지 모르는 재료 (점수에 넣지 않음)
     */
    public record Item(Long recipeId, String name, Integer cookTimeMin, String difficulty, double score,
                       double coverage, int missing, List<String> missingNames, List<String> expiringUsed,
                       List<String> unknownNames, boolean liked) {}

    public record Expiring(Long ingredientId, String name, int daysLeft) {}

    /**
     * @param needMore 조건에 맞는 저장된 레시피가 적어 AI 제안을 받아 보면 좋은지
     */
    public record RecommendResponse(List<Item> items, List<Expiring> expiringSoon, boolean needMore) {}

    public record AiRequest(Long modelId) {}

    public record AiResponse(Long jobId) {}
}
