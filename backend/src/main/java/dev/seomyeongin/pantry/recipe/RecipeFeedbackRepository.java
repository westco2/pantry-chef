package dev.seomyeongin.pantry.recipe;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RecipeFeedbackRepository extends JpaRepository<RecipeFeedback, RecipeFeedback.Key> {

    /** 가구 구성원 누구라도 이 평가를 준 레시피. */
    @Query(value = """
            SELECT DISTINCT f.recipe_id FROM recipe_feedback f
            JOIN household_member m ON m.user_id = f.user_id
            WHERE m.household_id = :householdId AND f.rating = :rating
            """, nativeQuery = true)
    List<Long> findRecipeIdsRatedByHousehold(Long householdId, String rating);

    /** [display_name, rating] 이 레시피에 대한 가구 구성원들의 평가. */
    @Query(value = """
            SELECT u.display_name, f.rating, f.user_id FROM recipe_feedback f
            JOIN household_member m ON m.user_id = f.user_id
            JOIN app_user u ON u.id = f.user_id
            WHERE m.household_id = :householdId AND f.recipe_id = :recipeId
            ORDER BY u.display_name
            """, nativeQuery = true)
    List<Object[]> findHouseholdRatings(Long householdId, Long recipeId);
}
