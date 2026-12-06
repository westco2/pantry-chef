package dev.seomyeongin.pantry.pantry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** 냉장고 변경 이력. 버린 양 · 재구매 주기 같은 통계는 이 테이블에서 계산한다. */
@Entity
@Table(name = "pantry_event")
public class PantryEvent {

    public enum Type { ADD, CONSUME, DISCARD, ADJUST }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "lot_id", nullable = false)
    private Long lotId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    /** 늘면 +, 줄면 − (기본 단위). */
    @Column(name = "qty_delta", nullable = false)
    private BigDecimal qtyDelta;

    private String reason;

    /** 요리하면서 쓴 양이면 그 요리 기록. */
    @Column(name = "cook_log_id")
    private Long cookLogId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 되돌린 시각. NULL이면 유효한 기록. 지우지 않고 표시만 한다. */
    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "canceled_by_user_id")
    private Long canceledByUserId;

    protected PantryEvent() {}

    public PantryEvent(Long lotId, Long userId, Type type, BigDecimal qtyDelta, String reason, Instant createdAt) {
        this.lotId = lotId;
        this.userId = userId;
        this.type = type;
        this.qtyDelta = qtyDelta;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    public static PantryEvent cooked(Long lotId, Long userId, BigDecimal amount, Long cookLogId, Instant now) {
        PantryEvent e = new PantryEvent(lotId, userId, Type.CONSUME, amount.negate(), "요리", now);
        e.cookLogId = cookLogId;
        return e;
    }

    public void cancel(Long userId, Instant now) {
        canceledAt = now;
        canceledByUserId = userId;
    }

    public Long getId() { return id; }
    public Long getLotId() { return lotId; }
    public Long getCookLogId() { return cookLogId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCanceledAt() { return canceledAt; }
    public Type getType() { return type; }
    public BigDecimal getQtyDelta() { return qtyDelta; }
}
