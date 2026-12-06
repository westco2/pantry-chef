package dev.seomyeongin.pantry.cook;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface CookLogRepository extends JpaRepository<CookLog, Long> {

    /** 취소용 행 잠금. 다른 가구의 기록은 없는 것처럼 다룬다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CookLog> findByIdAndHouseholdId(Long id, Long householdId);
}
