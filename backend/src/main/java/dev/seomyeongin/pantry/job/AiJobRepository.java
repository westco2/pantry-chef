package dev.seomyeongin.pantry.job;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiJobRepository extends JpaRepository<AiJob, Long> {
    Optional<AiJob> findByIdAndHouseholdId(Long id, Long householdId);

    /** 이 영수증으로 돌린 모델 비교 작업들. */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT * FROM ai_job
            WHERE household_id = :householdId AND type = 'RECEIPT_COMPARE'
              AND (payload ->> 'receiptId')::bigint = :receiptId
            ORDER BY id
            """, nativeQuery = true)
    java.util.List<AiJob> findCompareJobs(Long householdId, Long receiptId);
}
