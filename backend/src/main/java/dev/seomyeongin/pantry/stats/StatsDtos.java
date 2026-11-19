package dev.seomyeongin.pantry.stats;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class StatsDtos {
    private StatsDtos() {}

    public record Discarded(String name, BigDecimal qty, String unit, int times) {}

    /**
     * @param wasteRate 끝난 묶음 중 버린 비율 = 버림 / (다 씀 + 버림)
     */
    public record Pantry(int lotsAdded, int lotsUsedUp, int lotsDiscarded, Double wasteRate, List<Discarded> discarded) {}

    /**
     * @param editRate AI가 읽은 줄 중 사용자가 고친 비율. 낮을수록 인식이 정확했다.
     */
    public record Receipts(int confirmed, int aiLines, int editedLines, Double editRate, int userAddedLines) {}

    public record RecipeCount(String name, int times) {}

    public record Cooking(int cooks, List<RecipeCount> top) {}

    public record HouseholdStats(LocalDate from, LocalDate to, Pantry pantry, Receipts receipts, Cooking cooking) {}

    /**
     * 모델 · 작업 종류별. 처리 시간은 모델 로딩을 뺀 값.
     * @param receiptEditRate 이 모델이 처음 읽은 영수증에서 사용자가 고친 줄 비율 (영수증 인식만)
     */
    public record ModelStats(String model, String type, int jobs, int done, int failed, int invalidOutput,
                             Double outputValidRate, Long avgLatencyMs, Long p50LatencyMs, Long p90LatencyMs,
                             Double receiptEditRate) {}

    public record AiStats(LocalDate from, LocalDate to, List<ModelStats> models) {}
}
