package dev.seomyeongin.pantry.pantry;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 구매 묶음. 같은 재료라도 산 날마다 유통기한이 달라 한 번 산 것을 한 줄로 둔다.
 * 수량은 재료 기본 단위(g · ml · 개). 두 사람이 동시에 고치면 version으로 한쪽을 막는다.
 */
@Entity
@Table(name = "pantry_lot")
public class PantryLot {

    public enum Status { ACTIVE, USED_UP, DISCARDED }

    public enum Source { RECEIPT, MANUAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false, updatable = false)
    private Ingredient ingredient;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    @Column(name = "qty_initial", nullable = false, updatable = false)
    private BigDecimal qtyInitial;

    @Column(name = "qty_remaining", nullable = false)
    private BigDecimal qtyRemaining;

    @Column(name = "purchased_at", nullable = false)
    private LocalDate purchasedAt;

    @Column(name = "expires_at")
    private LocalDate expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source;

    /** 영수증으로 들어온 묶음이면 그 품목 줄. */
    @Column(name = "receipt_line_id", updatable = false)
    private Long receiptLineId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PantryLot() {}

    public PantryLot(Long householdId, Ingredient ingredient, Long createdByUserId, BigDecimal qty,
                     LocalDate purchasedAt, LocalDate expiresAt, Source source, Instant now) {
        if (qty.signum() <= 0) throw ApiException.badRequest("INVALID_QTY", "수량은 0보다 커야 해요");
        if (expiresAt != null && expiresAt.isBefore(purchasedAt)) {
            throw ApiException.badRequest("INVALID_EXPIRY", "유통기한이 구매일보다 빠를 수 없어요");
        }
        this.householdId = householdId;
        this.ingredient = ingredient;
        this.createdByUserId = createdByUserId;
        this.qtyInitial = qty;
        this.qtyRemaining = qty;
        this.purchasedAt = purchasedAt;
        this.expiresAt = expiresAt;
        this.source = source;
        this.status = Status.ACTIVE;
        this.createdAt = now;
    }

    public static PantryLot fromReceipt(Long householdId, Ingredient ingredient, Long createdByUserId, BigDecimal qty,
                                        LocalDate purchasedAt, LocalDate expiresAt, Long receiptLineId, Instant now) {
        PantryLot lot = new PantryLot(householdId, ingredient, createdByUserId, qty, purchasedAt, expiresAt,
                Source.RECEIPT, now);
        lot.receiptLineId = receiptLineId;
        return lot;
    }

    /** 사용. 남은 양보다 많이 쓸 수 없다. 다 쓰면 USED_UP. */
    public void consume(BigDecimal amount, Instant now) {
        requireActive();
        requirePositive(amount);
        if (amount.compareTo(qtyRemaining) > 0) {
            throw ApiException.badRequest("EXCEEDS_REMAINING", "남은 양보다 많이 쓸 수 없어요");
        }
        qtyRemaining = qtyRemaining.subtract(amount);
        if (qtyRemaining.signum() == 0) close(Status.USED_UP, now);
    }

    /** 버림. amount가 null이면 남은 것 전부. 다 버리면 DISCARDED. 버린 양을 돌려준다. */
    public BigDecimal discard(BigDecimal amount, Instant now) {
        requireActive();
        BigDecimal discarded = amount == null ? qtyRemaining : amount;
        requirePositive(discarded);
        if (discarded.compareTo(qtyRemaining) > 0) {
            throw ApiException.badRequest("EXCEEDS_REMAINING", "남은 양보다 많이 버릴 수 없어요");
        }
        qtyRemaining = qtyRemaining.subtract(discarded);
        if (qtyRemaining.signum() == 0) close(Status.DISCARDED, now);
        return discarded;
    }

    /**
     * 사용 · 버림을 취소해 그 양을 돌려놓는다. 다 쓰거나 버려 닫혔던 묶음은 다시 ACTIVE.
     * 보정(adjust)은 qty_initial을 넘겨 올릴 수 있어서 합이 qty_initial을 넘어도 막지 않는다
     * (취소는 기록의 정확한 역연산이어야 하므로 자르지 않는다).
     */
    public void restore(BigDecimal amount) {
        requirePositive(amount);
        qtyRemaining = qtyRemaining.add(amount);
        status = Status.ACTIVE;
        closedAt = null;
    }

    /** 실제 남은 양 · 유통기한으로 보정. 바뀐 수량(새 값 − 이전 값)을 돌려준다. */
    public BigDecimal adjust(BigDecimal newRemaining, LocalDate newExpiresAt, Instant now) {
        requireActive();
        BigDecimal delta = BigDecimal.ZERO;
        if (newExpiresAt != null) {
            if (newExpiresAt.isBefore(purchasedAt)) {
                throw ApiException.badRequest("INVALID_EXPIRY", "유통기한이 구매일보다 빠를 수 없어요");
            }
            expiresAt = newExpiresAt;
        }
        if (newRemaining != null) {
            if (newRemaining.signum() < 0) throw ApiException.badRequest("INVALID_QTY", "수량은 0 이상이어야 해요");
            delta = newRemaining.subtract(qtyRemaining);
            qtyRemaining = newRemaining;
            if (qtyRemaining.signum() == 0) close(Status.USED_UP, now);
        }
        return delta;
    }

    private void close(Status closedStatus, Instant now) {
        status = closedStatus;
        closedAt = now;
    }

    private void requireActive() {
        if (status != Status.ACTIVE) {
            throw ApiException.conflict("LOT_CLOSED", "이미 다 쓰거나 버린 재료예요");
        }
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw ApiException.badRequest("INVALID_QTY", "수량은 0보다 커야 해요");
        }
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public Ingredient getIngredient() { return ingredient; }
    public BigDecimal getQtyInitial() { return qtyInitial; }
    public BigDecimal getQtyRemaining() { return qtyRemaining; }
    public LocalDate getPurchasedAt() { return purchasedAt; }
    public LocalDate getExpiresAt() { return expiresAt; }
    public Status getStatus() { return status; }
    public Source getSource() { return source; }
}
