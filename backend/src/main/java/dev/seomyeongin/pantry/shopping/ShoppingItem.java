package dev.seomyeongin.pantry.shopping;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** 장보기 목록 한 줄. 양을 모르면 이름만 (예: 레시피의 "소금 약간"). */
@Entity
@Table(name = "shopping_item")
public class ShoppingItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    @Column(nullable = false)
    private String name;

    @Column(name = "ingredient_id")
    private Long ingredientId;

    private BigDecimal qty;

    private String unit;

    @Column(name = "source_recipe_id")
    private Long sourceRecipeId;

    @Column(nullable = false)
    private boolean checked;

    @Column(name = "checked_at")
    private Instant checkedAt;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShoppingItem() {}

    ShoppingItem(Long householdId, Long userId, String name, Long ingredientId, BigDecimal qty, String unit,
                 Long sourceRecipeId, Instant now) {
        this.householdId = householdId;
        this.createdByUserId = userId;
        this.name = name;
        this.ingredientId = ingredientId;
        this.qty = qty;
        this.unit = unit;
        this.sourceRecipeId = sourceRecipeId;
        this.createdAt = now;
    }

    void setAmount(BigDecimal qty, String unit) {
        this.qty = qty;
        this.unit = unit;
    }

    void setChecked(boolean checked, Instant now) {
        this.checked = checked;
        this.checkedAt = checked ? now : null;
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public String getName() { return name; }
    public Long getIngredientId() { return ingredientId; }
    public BigDecimal getQty() { return qty; }
    public String getUnit() { return unit; }
    public Long getSourceRecipeId() { return sourceRecipeId; }
    public boolean isChecked() { return checked; }
    public Instant getCreatedAt() { return createdAt; }
}
