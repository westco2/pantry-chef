package dev.seomyeongin.pantry.ingredient;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IngredientAliasRepository extends JpaRepository<IngredientAlias, Long> {
    List<IngredientAlias> findByIngredientIdIn(Collection<Long> ingredientIds);
}
