package dev.seomyeongin.pantry.cook;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.cook.CookDtos.CookPreview;
import dev.seomyeongin.pantry.cook.CookDtos.CookRequest;
import dev.seomyeongin.pantry.cook.CookDtos.CookResult;
import dev.seomyeongin.pantry.household.HouseholdService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CookController {

    private final CookService cook;
    private final HouseholdService households;

    public CookController(CookService cook, HouseholdService households) {
        this.cook = cook;
        this.households = households;
    }

    /** 확정 전에 어느 묶음에서 얼마를 뺄지 보여 준다. 실제 차감과 같은 계산. */
    @GetMapping("/api/recipes/{id}/cook-preview")
    CookPreview preview(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                        @RequestParam(required = false) Integer servings,
                        @RequestParam(required = false) List<Long> skip) {
        return cook.preview(households.requireHouseholdId(me.id()), id, servings, skip);
    }

    /** 잘못 누른 요리하기를 24시간 안에 되돌린다. */
    @PostMapping("/api/cook-logs/{id}/cancel")
    void cancel(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        cook.cancel(me.id(), households.requireHouseholdId(me.id()), id);
    }

    @PostMapping("/api/recipes/{id}/cook")
    CookResult cook(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                    @Valid @RequestBody(required = false) CookRequest req) {
        return cook.cook(me.id(), households.requireHouseholdId(me.id()), id,
                req == null ? null : req.servings(), req == null ? null : req.skipRowIds());
    }
}
