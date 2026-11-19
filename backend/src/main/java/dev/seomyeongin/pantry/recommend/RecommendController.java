package dev.seomyeongin.pantry.recommend;

import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.household.HouseholdService;
import dev.seomyeongin.pantry.recommend.RecommendDtos.AiRequest;
import dev.seomyeongin.pantry.recommend.RecommendDtos.AiResponse;
import dev.seomyeongin.pantry.recommend.RecommendDtos.RecommendResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RecommendController {

    private final RecommendService recommend;
    private final HouseholdService households;

    public RecommendController(RecommendService recommend, HouseholdService households) {
        this.recommend = recommend;
        this.households = households;
    }

    @GetMapping("/api/recommendations")
    RecommendResponse recommend(@AuthenticationPrincipal AppUserPrincipal me,
                                @RequestParam(defaultValue = "2") int maxMissing,
                                @RequestParam(defaultValue = "5") int limit) {
        return recommend.recommend(households.requireHouseholdId(me.id()), maxMissing, limit);
    }

    /** 202 {jobId}. 작업 결과의 dishes에 요리 이름 · 이유 · 쓰는 재료. */
    @PostMapping("/api/recommendations/ai")
    @ResponseStatus(HttpStatus.ACCEPTED)
    AiResponse ai(@AuthenticationPrincipal AppUserPrincipal me, @RequestBody(required = false) AiRequest req) {
        return new AiResponse(recommend.suggestWithAi(me.id(), households.requireHouseholdId(me.id()),
                req == null ? null : req.modelId()));
    }
}
