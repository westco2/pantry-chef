package dev.seomyeongin.pantry.shopping;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShoppingItemRepository extends JpaRepository<ShoppingItem, Long> {

    Optional<ShoppingItem> findByIdAndHouseholdId(Long id, Long householdId);

    /** 사야 할 것 먼저, 그 안에서는 넣은 순서. 산 것은 최근에 체크한 순. */
    List<ShoppingItem> findByHouseholdIdOrderByCheckedAscCheckedAtDescIdAsc(Long householdId);

    List<ShoppingItem> findByHouseholdIdAndCheckedFalse(Long householdId);

    List<ShoppingItem> findByHouseholdIdAndCheckedFalseAndIngredientIdIn(Long householdId, Collection<Long> ingredientIds);

    long deleteByHouseholdIdAndCheckedTrue(Long householdId);
}
