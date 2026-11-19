package dev.seomyeongin.pantry.recipe;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/** 사람마다 레시피 하나에 좋아요 또는 싫어요 하나. 가구에서 한 명이라도 싫어하면 추천하지 않는다. */
@Entity
@Table(name = "recipe_feedback")
@IdClass(RecipeFeedback.Key.class)
public class RecipeFeedback {

    public enum Rating { LIKE, DISLIKE }

    public record Key(Long userId, Long recipeId) implements Serializable {
        public Key() { this(null, null); }
    }

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "recipe_id")
    private Long recipeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Rating rating;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RecipeFeedback() {}

    RecipeFeedback(Long userId, Long recipeId, Rating rating, Instant now) {
        this.userId = userId;
        this.recipeId = recipeId;
        this.rating = rating;
        this.createdAt = now;
    }

    void change(Rating rating, Instant now) {
        this.rating = rating;
        this.createdAt = now;
    }

    public Long getUserId() { return userId; }
    public Long getRecipeId() { return recipeId; }
    public Rating getRating() { return rating; }
}
