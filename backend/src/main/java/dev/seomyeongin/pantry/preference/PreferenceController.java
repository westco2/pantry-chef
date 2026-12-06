package dev.seomyeongin.pantry.preference;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.preference.PreferenceDtos.MemberPreferenceView;
import dev.seomyeongin.pantry.preference.PreferenceDtos.PreferenceRequest;
import dev.seomyeongin.pantry.preference.PreferenceDtos.PreferenceView;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PreferenceController {

    private final PreferenceService preferences;
    private final HouseholdService households;

    public PreferenceController(PreferenceService preferences, HouseholdService households) {
        this.preferences = preferences;
        this.households = households;
    }

    @GetMapping("/api/me/preferences")
    PreferenceView mine(@AuthenticationPrincipal AppUserPrincipal me) {
        return preferences.mine(me.id());
    }

    /** {allergyIds, avoidIds}로 통째로 바꾼다. */
    @PutMapping("/api/me/preferences")
    PreferenceView replace(@AuthenticationPrincipal AppUserPrincipal me, @Valid @RequestBody PreferenceRequest req) {
        return preferences.replace(me.id(), req.allergyIds(), req.avoidIds());
    }

    /** 가구 구성원별 알레르기 · 기피 (읽기 전용). */
    @GetMapping("/api/households/me/preferences")
    List<MemberPreferenceView> household(@AuthenticationPrincipal AppUserPrincipal me) {
        return preferences.ofMembers(households.requireHouseholdId(me.id()));
    }
}
