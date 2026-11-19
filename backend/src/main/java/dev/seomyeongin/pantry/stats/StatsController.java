package dev.seomyeongin.pantry.stats;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.stats.StatsDtos.AiStats;
import dev.seomyeongin.pantry.stats.StatsDtos.HouseholdStats;
import java.time.LocalDate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatsController {

    private final StatsService stats;
    private final HouseholdService households;

    public StatsController(StatsService stats, HouseholdService households) {
        this.stats = stats;
        this.households = households;
    }

    /** 기본 기간: 최근 30일. */
    @GetMapping("/api/stats")
    HouseholdStats household(@AuthenticationPrincipal AppUserPrincipal me,
                             @RequestParam(required = false) LocalDate from,
                             @RequestParam(required = false) LocalDate to) {
        return stats.household(households.requireHouseholdId(me.id()), from, to);
    }

    @GetMapping("/api/ai/stats")
    AiStats ai(@AuthenticationPrincipal AppUserPrincipal me,
               @RequestParam(required = false) LocalDate from,
               @RequestParam(required = false) LocalDate to) {
        return stats.ai(households.requireHouseholdId(me.id()), from, to);
    }
}
