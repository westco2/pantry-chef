package dev.seomyeongin.pantry.ingredient;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** "파" → 대파처럼 다른 이름을 재료에 연결한다. 사용자가 영수증에서 고친 이름이 쌓인다. */
@Entity
@Table(name = "ingredient_alias")
public class IngredientAlias {

    public enum Source { SEED, AI, USER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ingredient_id", nullable = false)
    private Long ingredientId;

    @Column(name = "alias_normalized", nullable = false, unique = true)
    private String aliasNormalized;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected IngredientAlias() {}

    public IngredientAlias(Long ingredientId, String aliasNormalized, Source source, Instant createdAt) {
        this.ingredientId = ingredientId;
        this.aliasNormalized = aliasNormalized;
        this.source = source;
        this.createdAt = createdAt;
    }

    public Long getIngredientId() { return ingredientId; }
    public String getAliasNormalized() { return aliasNormalized; }
}
