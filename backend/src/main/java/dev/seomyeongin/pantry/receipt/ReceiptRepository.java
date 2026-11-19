package dev.seomyeongin.pantry.receipt;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptRepository extends JpaRepository<Receipt, Long> {
    Optional<Receipt> findByIdAndHouseholdId(Long id, Long householdId);

    List<Receipt> findTop50ByHouseholdIdOrderByCreatedAtDesc(Long householdId);
}
