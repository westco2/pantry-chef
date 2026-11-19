package dev.seomyeongin.pantry.job;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiJobRepository extends JpaRepository<AiJob, Long> {
    Optional<AiJob> findByIdAndHouseholdId(Long id, Long householdId);
}
