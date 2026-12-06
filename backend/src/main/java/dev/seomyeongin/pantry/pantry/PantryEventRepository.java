package dev.seomyeongin.pantry.pantry;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PantryEventRepository extends JpaRepository<PantryEvent, Long> {
    List<PantryEvent> findByLotIdOrderById(Long lotId);

    /**
     * 취소할 기록을 행 잠금으로 읽는다. 같은 기록을 동시에 취소하면 늦은 쪽이 기다렸다가
     * 이미 취소된 것을 보고 ALREADY_CANCELED를 받는다(수량이 두 번 돌아오지 않는다).
     * 다른 가구의 묶음 기록은 없는 것처럼 다룬다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from PantryEvent e
            where e.id = :id and e.lotId in (select l.id from PantryLot l where l.householdId = :householdId)
            """)
    Optional<PantryEvent> findForCancel(Long id, Long householdId);

    /** 그 요리에서 나온 사용 기록 (이미 취소된 것 포함). */
    @Query("select e from PantryEvent e where e.cookLogId = :cookLogId order by e.id")
    List<PantryEvent> findByCookLogId(Long cookLogId);
}
