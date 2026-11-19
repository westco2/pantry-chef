package dev.seomyeongin.pantry.recipe;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.recipe.RecipeDtos.LinkRequest;
import dev.seomyeongin.pantry.recipe.RecipeDtos.LookupRequest;
import dev.seomyeongin.pantry.recipe.RecipeDtos.LookupResponse;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeSummary;
import dev.seomyeongin.pantry.recipe.RecipeDtos.RecipeView;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes")
public class RecipeController {

    private final RecipeService recipes;
    private final FeedbackService feedback;
    private final HouseholdService households;

    public RecipeController(RecipeService recipes, FeedbackService feedback, HouseholdService households) {
        this.recipes = recipes;
        this.feedback = feedback;
        this.households = households;
    }

    public record RateRequest(RecipeFeedback.Rating rating) {}

    @GetMapping("/{id}/feedback")
    FeedbackService.FeedbackView feedback(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        return feedback.view(me.id(), household(me), id);
    }

    /** {"rating":"LIKE" | "DISLIKE" | null} */
    @org.springframework.web.bind.annotation.PutMapping("/{id}/feedback")
    FeedbackService.FeedbackView rate(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                                      @RequestBody RateRequest req) {
        return feedback.rate(me.id(), household(me), id, req.rating());
    }

    /** 저장된 레시피가 있으면 200 {recipeId}, 새로 만들면 202 {jobId}. */
    @PostMapping("/lookup")
    ResponseEntity<LookupResponse> lookup(@AuthenticationPrincipal AppUserPrincipal me,
                                          @Valid @RequestBody LookupRequest req) {
        LookupResponse res = recipes.lookup(me.id(), household(me), req.dishName(), req.modelId(),
                Boolean.TRUE.equals(req.regenerate()));
        return ResponseEntity.status(res.recipeId() != null ? HttpStatus.OK : HttpStatus.ACCEPTED).body(res);
    }

    @GetMapping
    List<RecipeSummary> list(@AuthenticationPrincipal AppUserPrincipal me, @RequestParam(required = false) String q) {
        household(me);
        return recipes.list(q);
    }

    @GetMapping("/{id}")
    RecipeView get(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id,
                   @RequestParam(required = false) Integer servings) {
        return recipes.view(household(me), id, servings);
    }

    @PostMapping("/{id}/ingredients/{rowId}/link")
    RecipeView link(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id, @PathVariable Long rowId,
                    @RequestParam(required = false) Integer servings, @Valid @RequestBody LinkRequest req) {
        return recipes.link(household(me), id, rowId, req.ingredientId(), servings);
    }

    private Long household(AppUserPrincipal me) {
        return households.requireHouseholdId(me.id());
    }
}
