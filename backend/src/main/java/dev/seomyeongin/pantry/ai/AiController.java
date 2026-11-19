package dev.seomyeongin.pantry.ai;

import dev.seomyeongin.pantry.ai.AiDtos.AiSettingsResponse;
import dev.seomyeongin.pantry.ai.AiDtos.ModelResponse;
import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AiController {

    private final AiSettingsService ai;
    private final HouseholdService households;

    public AiController(AiSettingsService ai, HouseholdService households) {
        this.ai = ai;
        this.households = households;
    }

    @GetMapping("/api/ai/models")
    List<ModelResponse> models() {
        return ai.listModels();
    }

    @GetMapping("/api/households/me/ai-settings")
    AiSettingsResponse settings(@AuthenticationPrincipal AppUserPrincipal me) {
        return ai.get(households.requireHouseholdId(me.id()));
    }

    /** 본문 예: {"RECEIPT_PARSE": 3, "RECIPE_GEN": null} */
    @PutMapping("/api/households/me/ai-settings")
    AiSettingsResponse update(@AuthenticationPrincipal AppUserPrincipal me, @RequestBody Map<AiTask, Long> changes) {
        return ai.update(households.requireHouseholdId(me.id()), changes);
    }
}
