package dev.seomyeongin.pantry.household;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdDtos.CreateRequest;
import dev.seomyeongin.pantry.household.HouseholdDtos.HouseholdResponse;
import dev.seomyeongin.pantry.household.HouseholdDtos.JoinRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/households")
public class HouseholdController {

    private final HouseholdService service;

    public HouseholdController(HouseholdService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    HouseholdResponse create(@AuthenticationPrincipal AppUserPrincipal me, @Valid @RequestBody CreateRequest req) {
        return service.create(me.id(), req.name());
    }

    @PostMapping("/join")
    HouseholdResponse join(@AuthenticationPrincipal AppUserPrincipal me, @Valid @RequestBody JoinRequest req) {
        return service.join(me.id(), req.inviteCode());
    }

    @GetMapping("/me")
    HouseholdResponse mine(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.mine(me.id());
    }
}
