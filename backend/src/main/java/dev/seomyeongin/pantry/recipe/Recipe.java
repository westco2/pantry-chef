package dev.seomyeongin.pantry.recipe;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 레시피. 가구와 상관없이 함께 쓴다. 같은 이름을 다시 찾으면 가장 최근 것을 돌려준다. */
@Entity
@Table(name = "recipe")
public class Recipe {

    public enum Source { AI, USER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "name_normalized", nullable = false)
    private String nameNormalized;

    @Column(nullable = false)
    private int servings;

    @Column(name = "cook_time_min")
    private Integer cookTimeMin;

    private String difficulty;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String steps;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;

    @Column(name = "model_id")
    private Long modelId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<RecipeIngredient> ingredients = new ArrayList<>();

    protected Recipe() {}

    Recipe(String name, String nameNormalized, int servings, Integer cookTimeMin, String difficulty, String stepsJson,
           Source source, Long modelId, Instant now) {
        this.name = name;
        this.nameNormalized = nameNormalized;
        this.servings = servings;
        this.cookTimeMin = cookTimeMin;
        this.difficulty = difficulty;
        this.steps = stepsJson;
        this.source = source;
        this.modelId = modelId;
        this.createdAt = now;
    }

    void addIngredient(RecipeIngredient ri) {
        ri.attachTo(this, ingredients.size() + 1);
        ingredients.add(ri);
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public int getServings() { return servings; }
    public Integer getCookTimeMin() { return cookTimeMin; }
    public String getDifficulty() { return difficulty; }
    public String getSteps() { return steps; }
    public Source getSource() { return source; }
    public Long getModelId() { return modelId; }
    public Instant getCreatedAt() { return createdAt; }
    public List<RecipeIngredient> getIngredients() { return ingredients; }
}
