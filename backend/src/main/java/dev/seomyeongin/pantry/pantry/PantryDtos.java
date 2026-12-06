package dev.seomyeongin.pantry.pantry;

import dev.seomyeongin.pantry.ingredient.Unit;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PantryDtos {
    private PantryDtos() {}

    public record AddLotRequest(
            @NotNull Long ingredientId,
            @NotNull @Positive BigDecimal qty,
            @NotNull Unit unit,
            LocalDate purchasedAt,
            LocalDate expiresAt) {}

    public record ConsumeRequest(@NotNull @Positive BigDecimal qty, @NotNull Unit unit) {}

    /** qty · unit을 비우면 남은 것 전부를 버린다. */
    public record DiscardRequest(@Positive BigDecimal qty, Unit unit, @Size(max = 200) String reason) {}

    public record AdjustRequest(@PositiveOrZero BigDecimal qtyRemaining, Unit unit, LocalDate expiresAt) {}

    public record LotResponse(Long id, Long ingredientId, String ingredientName, BigDecimal qtyInitial,
                              BigDecimal qtyRemaining, Unit unit, LocalDate purchasedAt, LocalDate expiresAt,
                              Integer daysLeft, PantryLot.Status status, PantryLot.Source source) {}

    /** 재료별로 묶은 냉장고 목록 한 줄. */
    public record PantryItem(Long ingredientId, String ingredientName, String category, BigDecimal totalQty,
                             Unit unit, LocalDate nearestExpiresAt, Integer daysLeft, List<LotResponse> lots) {}

    /**
     * 최근 기록 한 줄. 요리는 한 줄로 묶는다(그 요리에서 나온 사용은 따로 내보내지 않는다).
     * @param kind          CONSUME · DISCARD · COOK
     * @param id            CONSUME · DISCARD는 이벤트 id, COOK은 cook_log id (취소 API의 id)
     * @param ingredientName COOK이면 null
     * @param qty           COOK이면 null
     * @param cancelable    아직 취소되지 않았고 24시간 안인지 (서버가 계산)
     */
    public record HistoryEntry(String kind, Long id, String ingredientName, BigDecimal qty, Unit unit, String reason,
                               String recipeName, String userName, java.time.Instant at, java.time.Instant canceledAt,
                               boolean cancelable) {}
}
