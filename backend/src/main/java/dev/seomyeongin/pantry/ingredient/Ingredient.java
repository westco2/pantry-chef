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

/** 재료 사전. 가구와 상관없이 모두가 함께 쓴다. */
@Entity
@Table(name = "ingredient")
public class Ingredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "canonical_name", nullable = false, unique = true)
    private String canonicalName;

    @Column(nullable = false)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false)
    private UnitType unitType;

    @Column(name = "default_shelf_life_days")
    private Integer defaultShelfLifeDays;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Ingredient() {}

    public Ingredient(String canonicalName, String category, UnitType unitType,
                      Integer defaultShelfLifeDays, Instant createdAt) {
        this.canonicalName = canonicalName;
        this.category = category;
        this.unitType = unitType;
        this.defaultShelfLifeDays = defaultShelfLifeDays;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getCanonicalName() { return canonicalName; }
    public String getCategory() { return category; }
    public UnitType getUnitType() { return unitType; }
    public Integer getDefaultShelfLifeDays() { return defaultShelfLifeDays; }
}
