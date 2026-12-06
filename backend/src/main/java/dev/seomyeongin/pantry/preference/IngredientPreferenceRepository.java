package dev.seomyeongin.pantry.preference;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface IngredientPreferenceRepository extends JpaRepository<IngredientPreference, IngredientPreference.Key> {

    /**
     * 통째로 바꿀 때 먼저 지운다. 파생 삭제 메서드는 flush 순서상 insert 뒤에 실행돼
     * 같은 (사람, 재료)를 다시 넣으면 기본키가 겹치므로, 바로 실행되는 쿼리로 지운다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM user_ingredient_preference WHERE user_id = :userId", nativeQuery = true)
    void deleteAllOf(Long userId);

    /**
     * 같은 사람의 PUT이 동시에 오면 둘 다 먼저 지우고 같은 (사람, 재료)를 넣다가 기본키가 겹쳐 500이 난다.
     * 사용자 행을 잠가 한 사람의 저장을 한 줄로 세운다 (나중 것이 기다렸다가 이긴다).
     */
    @Query(value = "SELECT id FROM app_user WHERE id = :userId FOR UPDATE", nativeQuery = true)
    Long lockUser(Long userId);

    /** [user_id, ingredient_id, canonical_name, kind] 한 사람의 선호. 재료 이름순. */
    @Query(value = """
            SELECT p.user_id, p.ingredient_id, i.canonical_name, p.kind FROM user_ingredient_preference p
            JOIN ingredient i ON i.id = p.ingredient_id
            WHERE p.user_id = :userId
            ORDER BY i.canonical_name
            """, nativeQuery = true)
    List<Object[]> findOf(Long userId);

    /** [user_id, display_name, ingredient_id, canonical_name, kind] 이 가구 구성원 전원의 선호. 가입 순 · 재료 이름순. */
    @Query(value = """
            SELECT p.user_id, u.display_name, p.ingredient_id, i.canonical_name, p.kind
            FROM user_ingredient_preference p
            JOIN household_member m ON m.user_id = p.user_id
            JOIN app_user u ON u.id = p.user_id
            JOIN ingredient i ON i.id = p.ingredient_id
            WHERE m.household_id = :householdId
            ORDER BY m.joined_at, u.id, i.canonical_name
            """, nativeQuery = true)
    List<Object[]> findOfHousehold(Long householdId);
}
