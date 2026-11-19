package dev.seomyeongin.pantry.pantry;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PantryLotRepository extends JpaRepository<PantryLot, Long> {

    /** 다른 가구의 묶음은 없는 것처럼 다룬다 (존재 여부도 알려 주지 않는다). */
    Optional<PantryLot> findByIdAndHouseholdId(Long id, Long householdId);

    @Query("""
            select l from PantryLot l join fetch l.ingredient
            where l.householdId = :householdId and l.status = dev.seomyeongin.pantry.pantry.PantryLot.Status.ACTIVE
            order by l.expiresAt asc nulls last, l.id
            """)
    List<PantryLot> findActiveWithIngredient(Long householdId);

    /** 요리할 때 차감 순서: 유통기한이 가까운 것부터, 기한이 없으면 맨 뒤, 같으면 먼저 산 것. */
    @Query("""
            select l from PantryLot l join fetch l.ingredient
            where l.householdId = :householdId and l.ingredient.id in :ingredientIds
              and l.status = dev.seomyeongin.pantry.pantry.PantryLot.Status.ACTIVE
            order by l.expiresAt asc nulls last, l.purchasedAt, l.id
            """)
    List<PantryLot> findActiveFifo(Long householdId, java.util.Collection<Long> ingredientIds);

    /** [ingredientId, 남은 양 합계(기본 단위)] */
    @Query("""
            select l.ingredient.id, sum(l.qtyRemaining) from PantryLot l
            where l.householdId = :householdId and l.status = dev.seomyeongin.pantry.pantry.PantryLot.Status.ACTIVE
            group by l.ingredient.id
            """)
    List<Object[]> sumActiveByIngredient(Long householdId);
}
