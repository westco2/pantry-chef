package dev.seomyeongin.pantry.preference;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/** 사람 한 명이 재료 하나에 갖는 알레르기 또는 기피. 한 재료에는 둘 중 하나만 (기본키가 사람 + 재료). */
@Entity
@Table(name = "user_ingredient_preference")
@IdClass(IngredientPreference.Key.class)
public class IngredientPreference {

    public enum Kind { ALLERGY, AVOID }

    public record Key(Long userId, Long ingredientId) implements Serializable {
        public Key() { this(null, null); }
    }

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "ingredient_id")
    private Long ingredientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected IngredientPreference() {}

    IngredientPreference(Long userId, Long ingredientId, Kind kind, Instant createdAt) {
        this.userId = userId;
        this.ingredientId = ingredientId;
        this.kind = kind;
        this.createdAt = createdAt;
    }
}
