package dev.seomyeongin.pantry.recipe;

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

/** 레시피 재료 한 줄. 재료 사전에 연결되지 않으면 ingredientId가 비어 "확인 필요"로 보인다. */
@Entity
@Table(name = "recipe_ingredient")
public class RecipeIngredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false, updatable = false)
    private Recipe recipe;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String name;

    @Column(name = "ingredient_id")
    private Long ingredientId;

    private BigDecimal qty;

    private String unit;

    @Column(nullable = false)
    private boolean optional;

    protected RecipeIngredient() {}

    RecipeIngredient(String name, Long ingredientId, BigDecimal qty, String unit, boolean optional) {
        this.name = name;
        this.ingredientId = ingredientId;
        this.qty = qty;
        this.unit = unit;
        this.optional = optional;
    }

    void attachTo(Recipe recipe, int position) {
        this.recipe = recipe;
        this.position = position;
    }

    void linkIngredient(Long ingredientId) {
        this.ingredientId = ingredientId;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public Long getIngredientId() { return ingredientId; }
    public BigDecimal getQty() { return qty; }
    public String getUnit() { return unit; }
    public boolean isOptional() { return optional; }
}
