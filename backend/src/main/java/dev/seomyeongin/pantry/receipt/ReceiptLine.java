package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.ingredient.Unit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 영수증 품목 한 줄. 원문 · AI 제안 · 사용자 최종값을 모두 남겨서
 * "AI가 맞힌 비율", "사람이 고친 비율"을 SQL로 바로 셀 수 있게 한다.
 */
@Entity
@Table(name = "receipt_line")
public class ReceiptLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receipt_id", nullable = false, updatable = false)
    private Receipt receipt;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    // ── 원문
    @Column(name = "raw_name") private String rawName;
    @Column(name = "raw_qty") private BigDecimal rawQty;
    @Column(name = "raw_price") private Integer rawPrice;

    // ── AI 제안
    @Column(name = "ai_is_ingredient") private Boolean aiIsIngredient;
    @Column(name = "ai_name") private String aiName;
    @Column(name = "ai_ingredient_id") private Long aiIngredientId;
    @Column(name = "ai_qty") private BigDecimal aiQty;
    @Column(name = "ai_unit") private String aiUnit;
    @Column(name = "ai_expires_at") private LocalDate aiExpiresAt;

    // ── 최종값
    @Column(name = "ingredient_id") private Long ingredientId;
    @Column(name = "qty") private BigDecimal qty;
    @Column(name = "unit") private String unit;
    @Column(name = "expires_at") private LocalDate expiresAt;
    @Column(nullable = false) private boolean excluded;
    @Column(name = "user_added", nullable = false) private boolean userAdded;
    @Column(name = "edited") private Boolean edited;

    protected ReceiptLine() {}

    /** AI가 읽은 줄. 최종값은 처음에 AI 제안과 같다. 재료가 아니라고 본 줄은 빼 둔다. */
    static ReceiptLine fromSuggestion(int lineNo, String rawName, BigDecimal rawQty, Integer rawPrice,
                                      boolean isIngredient, String aiName, Long aiIngredientId,
                                      BigDecimal aiQty, Unit aiUnit, LocalDate aiExpiresAt) {
        ReceiptLine l = new ReceiptLine();
        l.lineNo = lineNo;
        l.rawName = rawName;
        l.rawQty = rawQty;
        l.rawPrice = rawPrice;
        l.aiIsIngredient = isIngredient;
        l.aiName = aiName;
        l.aiIngredientId = aiIngredientId;
        l.aiQty = aiQty;
        l.aiUnit = aiUnit == null ? null : aiUnit.label();
        l.aiExpiresAt = aiExpiresAt;
        l.ingredientId = aiIngredientId;
        l.qty = aiQty;
        l.unit = l.aiUnit;
        l.expiresAt = aiExpiresAt;
        l.excluded = !isIngredient;
        return l;
    }

    /** 영수증에 없던 줄을 사용자가 직접 추가. */
    static ReceiptLine userAdded(int lineNo, Long ingredientId, BigDecimal qty, Unit unit, LocalDate expiresAt) {
        ReceiptLine l = new ReceiptLine();
        l.lineNo = lineNo;
        l.userAdded = true;
        l.ingredientId = ingredientId;
        l.qty = qty;
        l.unit = unit.label();
        l.expiresAt = expiresAt;
        return l;
    }

    void attachTo(Receipt receipt) {
        this.receipt = receipt;
    }

    void changeIngredient(Long ingredientId, LocalDate defaultExpiresAt) {
        this.ingredientId = ingredientId;
        this.expiresAt = defaultExpiresAt;
    }

    void changeQty(BigDecimal qty, Unit unit) {
        if (qty != null) this.qty = qty;
        if (unit != null) this.unit = unit.label();
    }

    void changeExpiresAt(LocalDate expiresAt) {
        this.expiresAt = expiresAt;
    }

    void setExcluded(boolean excluded) {
        this.excluded = excluded;
    }

    /** 확정할 때 AI 제안과 최종값이 다른지 기록한다. */
    boolean markEdited() {
        boolean aiExcluded = !Boolean.TRUE.equals(aiIsIngredient);
        boolean changed;
        if (userAdded) changed = true;
        else if (excluded != aiExcluded) changed = true;
        else if (excluded) changed = false; // 둘 다 뺀 줄
        else changed = !Objects.equals(ingredientId, aiIngredientId)
                || !sameNumber(qty, aiQty)
                || !Objects.equals(unit, aiUnit)
                || !Objects.equals(expiresAt, aiExpiresAt);
        this.edited = changed;
        return changed;
    }

    private static boolean sameNumber(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    public Long getId() { return id; }
    public Receipt getReceipt() { return receipt; }
    public int getLineNo() { return lineNo; }
    public String getRawName() { return rawName; }
    public BigDecimal getRawQty() { return rawQty; }
    public Integer getRawPrice() { return rawPrice; }
    public Boolean getAiIsIngredient() { return aiIsIngredient; }
    public String getAiName() { return aiName; }
    public Long getAiIngredientId() { return aiIngredientId; }
    public BigDecimal getAiQty() { return aiQty; }
    public String getAiUnit() { return aiUnit; }
    public LocalDate getAiExpiresAt() { return aiExpiresAt; }
    public Long getIngredientId() { return ingredientId; }
    public BigDecimal getQty() { return qty; }
    public String getUnit() { return unit; }
    public LocalDate getExpiresAt() { return expiresAt; }
    public boolean isExcluded() { return excluded; }
    public boolean isUserAdded() { return userAdded; }
    /** 확정 시 계산한 값. 확정 전에는 null. */
    public Boolean getEditedFlag() { return edited; }
}
