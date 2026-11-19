package dev.seomyeongin.pantry.ai;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdAiSettingRepository extends JpaRepository<HouseholdAiSetting, HouseholdAiSetting.Key> {
    List<HouseholdAiSetting> findByHouseholdId(Long householdId);
}
