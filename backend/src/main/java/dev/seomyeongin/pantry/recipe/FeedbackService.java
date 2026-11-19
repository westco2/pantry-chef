package dev.seomyeongin.pantry.recipe;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FeedbackService {

    private final RecipeFeedbackRepository feedback;
    private final RecipeService recipes;
    private final Clock clock;

    public FeedbackService(RecipeFeedbackRepository feedback, RecipeService recipes, Clock clock) {
        this.feedback = feedback;
        this.recipes = recipes;
        this.clock = clock;
    }

    public record Rated(String displayName, RecipeFeedback.Rating rating, boolean mine) {}

    public record FeedbackView(RecipeFeedback.Rating mine, List<Rated> household) {}

    /** rating이 null이면 평가를 지운다. */
    @Transactional
    public FeedbackView rate(Long userId, Long householdId, Long recipeId, RecipeFeedback.Rating rating) {
        recipes.find(recipeId);
        var key = new RecipeFeedback.Key(userId, recipeId);
        if (rating == null) {
            feedback.deleteById(key);
        } else {
            feedback.findById(key).ifPresentOrElse(f -> f.change(rating, clock.instant()),
                    () -> feedback.save(new RecipeFeedback(userId, recipeId, rating, clock.instant())));
        }
        feedback.flush();
        return view(userId, householdId, recipeId);
    }

    @Transactional(readOnly = true)
    public FeedbackView view(Long userId, Long householdId, Long recipeId) {
        RecipeFeedback.Rating mine = null;
        List<Rated> all = new java.util.ArrayList<>();
        for (Object[] row : feedback.findHouseholdRatings(householdId, recipeId)) {
            boolean isMine = ((Number) row[2]).longValue() == userId;
            RecipeFeedback.Rating r = RecipeFeedback.Rating.valueOf((String) row[1]);
            if (isMine) mine = r;
            all.add(new Rated((String) row[0], r, isMine));
        }
        return new FeedbackView(mine, all);
    }

    /** 가구에서 한 명이라도 싫어요한 레시피. */
    @Transactional(readOnly = true)
    public Set<Long> dislikedByHousehold(Long householdId) {
        return new HashSet<>(feedback.findRecipeIdsRatedByHousehold(householdId, "DISLIKE"));
    }

    @Transactional(readOnly = true)
    public Set<Long> likedByHousehold(Long householdId) {
        return new HashSet<>(feedback.findRecipeIdsRatedByHousehold(householdId, "LIKE"));
    }
}
