package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.job.AiJob;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ReceiptDtos {
    private ReceiptDtos() {}

    public record UploadResponse(Long receiptId, Long jobId) {}

    public record ReceiptSummary(Long id, Receipt.Status status, String storeName, LocalDate purchasedAt,
                                 Instant createdAt) {}

    /**
     * @param canConfirm 고칠 것이 남지 않아 바로 확정할 수 있는지
     */
    public record ReceiptResponse(Long id, Receipt.Status status, String storeName, LocalDate purchasedAt,
                                  Integer totalAmount, String model, Long parseMs, Long jobId,
                                  AiJob.Status jobStatus, String error, Instant createdAt, Instant confirmedAt,
                                  boolean canConfirm, List<LineResponse> lines) {}

    /** AI가 처음 제안한 값. 사용자가 직접 추가한 줄이면 null. */
    public record Suggestion(boolean isIngredient, String name, Long ingredientId, String ingredientName,
                             BigDecimal qty, String unit, LocalDate expiresAt) {}

    /**
     * @param problems 확정 전에 고쳐야 할 것: NO_INGREDIENT, NO_QTY, NO_UNIT, UNIT_MISMATCH, INVALID_EXPIRY
     */
    public record LineResponse(Long id, int lineNo, String rawName, BigDecimal rawQty, Integer rawPrice,
                               boolean userAdded, Suggestion suggestion, Long ingredientId, String ingredientName,
                               BigDecimal qty, String unit, LocalDate expiresAt, boolean excluded,
                               List<String> problems) {}

    /** 보낸 필드만 바꾼다. 재료를 바꾸고 유통기한을 비우면 새 재료의 기본 유통기한을 넣는다. */
    public record LinePatch(Long ingredientId, @Positive BigDecimal qty, Unit unit, LocalDate expiresAt,
                            Boolean excluded) {}

    public record AddLineRequest(@NotNull Long ingredientId, @NotNull @Positive BigDecimal qty, @NotNull Unit unit,
                                 LocalDate expiresAt) {}

    public record ReceiptPatch(LocalDate purchasedAt, @Size(max = 100) String storeName) {}

    public record ReparseRequest(Long modelId) {}

    /**
     * @param editedLines    AI 제안과 다르게 확정한 줄 수 (수정 비율 측정)
     * @param aliasesLearned 이번에 재료 사전에 새로 붙은 별칭
     * @param shoppingChecked 장보기 목록에서 산 것으로 체크한 줄 수
     */
    public record ConfirmResponse(Long receiptId, int lotsCreated, int editedLines, int totalLines,
                                  List<String> aliasesLearned, int shoppingChecked) {}

    public record CompareRequest(@jakarta.validation.constraints.NotEmpty
                                 @jakarta.validation.constraints.Size(max = 5) List<Long> modelIds) {}

    public record CompareStarted(Long modelId, String model, Long jobId) {}

    /** 처음 인식(사용자가 고친 기록)으로 본 정확도: 고치지 않은 줄 / 냉장고에 넣은 줄. */
    public record Baseline(String model, Long parseMs, int truthLines, int uneditedLines, double accuracy) {}

    /** 모델 하나로 다시 읽은 결과와 채점. 작업이 끝나기 전에는 숫자가 비어 있다. */
    public record CompareResult(Long jobId, String model, AiJob.Status status, Long latencyMs, Boolean outputValid,
                                String error, Integer found, Integer ingredientCorrect, Integer qtyCorrect,
                                Integer fullyCorrect, Double accuracy, Instant createdAt) {}

    public record CompareResponse(Long receiptId, int truthLines, Baseline baseline, List<CompareResult> results) {}
}
