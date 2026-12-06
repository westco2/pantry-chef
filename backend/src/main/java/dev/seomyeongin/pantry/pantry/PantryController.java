package dev.seomyeongin.pantry.pantry;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.pantry.PantryDtos.AddLotRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.AdjustRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.ConsumeRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.DiscardRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.HistoryEntry;
import dev.seomyeongin.pantry.pantry.PantryDtos.LotResponse;
import dev.seomyeongin.pantry.pantry.PantryDtos.PantryItem;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pantry")
public class PantryController {

    private final PantryService pantry;
    private final HouseholdService households;
    private final PantryHistoryService history;

    public PantryController(PantryService pantry, HouseholdService households, PantryHistoryService history) {
        this.history = history;
        this.pantry = pantry;
        this.households = households;
    }

    @GetMapping
    List<PantryItem> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return pantry.list(households.requireHouseholdId(me.id()));
    }

    @PostMapping("/lots")
    @ResponseStatus(HttpStatus.CREATED)
    LotResponse add(@AuthenticationPrincipal AppUserPrincipal me, @Valid @RequestBody AddLotRequest req) {
        return pantry.addLot(me.id(), households.requireHouseholdId(me.id()), req);
    }

    @PostMapping("/lots/{id}/consume")
    LotResponse consume(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                        @Valid @RequestBody ConsumeRequest req) {
        return pantry.consume(me.id(), households.requireHouseholdId(me.id()), id, req);
    }

    @PostMapping("/lots/{id}/discard")
    LotResponse discard(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                        @Valid @RequestBody DiscardRequest req) {
        return pantry.discard(me.id(), households.requireHouseholdId(me.id()), id, req);
    }

    @PatchMapping("/lots/{id}")
    LotResponse adjust(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                       @Valid @RequestBody AdjustRequest req) {
        return pantry.adjust(me.id(), households.requireHouseholdId(me.id()), id, req);
    }

    /** 직접 사용 · 버림 취소. 수량을 돌려받은 묶음을 응답한다. */
    @PostMapping("/events/{id}/cancel")
    LotResponse cancel(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        return pantry.cancel(me.id(), households.requireHouseholdId(me.id()), id);
    }

    /** 최근 사용 · 버림 · 요리 기록 (최신순). */
    @GetMapping("/history")
    List<HistoryEntry> history(@AuthenticationPrincipal AppUserPrincipal me,
                               @RequestParam(defaultValue = "30") int limit) {
        return history.recent(households.requireHouseholdId(me.id()), limit);
    }
}
