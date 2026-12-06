package dev.seomyeongin.pantry.cook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** 요리한 기록. 이때 쓴 재료는 pantry_event.cook_log_id로 이어진다. */
@Entity
@Table(name = "cook_log")
public class CookLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "recipe_id", nullable = false, updatable = false)
    private Long recipeId;

    @Column(nullable = false, updatable = false)
    private int servings;

    @Column(name = "cooked_at", nullable = false, updatable = false)
    private Instant cookedAt;

    /** 되돌린 시각. NULL이면 유효한 기록. */
    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "canceled_by_user_id")
    private Long canceledByUserId;

    protected CookLog() {}

    CookLog(Long householdId, Long userId, Long recipeId, int servings, Instant now) {
        this.householdId = householdId;
        this.userId = userId;
        this.recipeId = recipeId;
        this.servings = servings;
        this.cookedAt = now;
    }

    public void cancel(Long userId, Instant now) {
        canceledAt = now;
        canceledByUserId = userId;
    }

    public Long getId() { return id; }
    public Instant getCookedAt() { return cookedAt; }
    public Instant getCanceledAt() { return canceledAt; }
}
