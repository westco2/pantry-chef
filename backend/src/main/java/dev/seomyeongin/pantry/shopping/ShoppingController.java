package dev.seomyeongin.pantry.shopping;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.AddRequest;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.FromRecipeRequest;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.FromRecipeResponse;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.ItemResponse;
import dev.seomyeongin.pantry.shopping.ShoppingDtos.PatchRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shopping-items")
public class ShoppingController {

    private final ShoppingService shopping;
    private final HouseholdService households;

    public ShoppingController(ShoppingService shopping, HouseholdService households) {
        this.shopping = shopping;
        this.households = households;
    }

    @GetMapping
    List<ItemResponse> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return shopping.list(household(me));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ItemResponse add(@AuthenticationPrincipal AppUserPrincipal me, @Valid @RequestBody AddRequest req) {
        return shopping.add(me.id(), household(me), req);
    }

    @PostMapping("/from-recipe/{recipeId}")
    FromRecipeResponse fromRecipe(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long recipeId,
                                  @Valid @RequestBody(required = false) FromRecipeRequest req) {
        return shopping.fromRecipe(me.id(), household(me), recipeId, req);
    }

    @PatchMapping("/{id}")
    ItemResponse patch(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                       @Valid @RequestBody PatchRequest req) {
        return shopping.patch(household(me), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        shopping.delete(household(me), id);
    }

    /** 산 것(체크한 줄) 지우기. */
    @DeleteMapping("/checked")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearChecked(@AuthenticationPrincipal AppUserPrincipal me) {
        shopping.clearChecked(household(me));
    }

    private Long household(AppUserPrincipal me) {
        return households.requireHouseholdId(me.id());
    }
}
