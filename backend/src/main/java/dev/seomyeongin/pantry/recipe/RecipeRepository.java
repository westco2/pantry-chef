package dev.seomyeongin.pantry.recipe;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    Optional<Recipe> findFirstByNameNormalizedOrderByCreatedAtDescIdDesc(String nameNormalized);

    /** 이름마다 가장 최근 레시피 하나씩, 최근 순. pattern은 LIKE 특수문자를 이스케이프한 값. */
    @Query(value = """
            SELECT * FROM (
                SELECT DISTINCT ON (name_normalized) * FROM recipe
                WHERE name_normalized LIKE :pattern
                ORDER BY name_normalized, created_at DESC, id DESC
            ) latest
            ORDER BY created_at DESC
            LIMIT :limit
            """, nativeQuery = true)
    List<Recipe> findLatestPerName(String pattern, int limit);
}
