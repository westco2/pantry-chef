package dev.seomyeongin.pantry.pantry;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PantryEventRepository extends JpaRepository<PantryEvent, Long> {
    List<PantryEvent> findByLotIdOrderById(Long lotId);
}
