package dev.seomyeongin.pantry.preference;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

public final class PreferenceDtos {
    private PreferenceDtos() {}

    public record IngredientRef(Long ingredientId, String name) {}

    public record PreferenceView(List<IngredientRef> allergies, List<IngredientRef> avoids) {}

    public record MemberPreferenceView(Long userId, String displayName, List<IngredientRef> allergies,
                                       List<IngredientRef> avoids) {}

    /** 통째로 바꾼다. 같은 재료가 양쪽에 있으면 400. */
    public record PreferenceRequest(@NotNull @Size(max = 200) List<Long> allergyIds,
                                    @NotNull @Size(max = 200) List<Long> avoidIds) {}

    /**
     * 가구 구성원 전원의 선호를 재료 기준으로 모은 것. 값은 그 재료를 가진 사람의 이름(가입 순).
     * 추천 · 레시피가 재료 줄마다 한 번씩 찾아보는 용도라 재료 id를 키로 둔다.
     */
    public record HouseholdPreferences(Map<Long, List<String>> allergy, Map<Long, List<String>> avoid) {
        public List<String> allergyOf(Long ingredientId) {
            return ingredientId == null ? List.of() : allergy.getOrDefault(ingredientId, List.of());
        }

        public List<String> avoidOf(Long ingredientId) {
            return ingredientId == null ? List.of() : avoid.getOrDefault(ingredientId, List.of());
        }
    }
}
