package dev.seomyeongin.pantry.ingredient;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IngredientRepository extends JpaRepository<Ingredient, Long> {

    /** 표준 이름이나 별칭이 정확히 같은 재료. normalized는 IngredientNames.normalize 결과. */
    @Query(value = """
            SELECT i.* FROM ingredient i
            WHERE regexp_replace(lower(i.canonical_name), '\\s', '', 'g') = :normalized
               OR EXISTS (SELECT 1 FROM ingredient_alias a
                          WHERE a.ingredient_id = i.id AND a.alias_normalized = :normalized)
            LIMIT 1
            """, nativeQuery = true)
    Optional<Ingredient> findByExactName(String normalized);

    /** 자동완성. 정확히 일치 → 짧은 이름 순. pattern은 LIKE 특수문자를 이스케이프한 값. */
    @Query(value = """
            SELECT i.* FROM ingredient i
            WHERE regexp_replace(lower(i.canonical_name), '\\s', '', 'g') LIKE :pattern
               OR EXISTS (SELECT 1 FROM ingredient_alias a
                          WHERE a.ingredient_id = i.id AND a.alias_normalized LIKE :pattern)
            ORDER BY (regexp_replace(lower(i.canonical_name), '\\s', '', 'g') = :normalized
                      OR EXISTS (SELECT 1 FROM ingredient_alias a
                                 WHERE a.ingredient_id = i.id AND a.alias_normalized = :normalized)) DESC,
                     length(i.canonical_name), i.canonical_name
            LIMIT 20
            """, nativeQuery = true)
    List<Ingredient> search(String normalized, String pattern);
}
