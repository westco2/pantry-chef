package dev.seomyeongin.pantry.preference;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.household.HouseholdMemberRepository;
import dev.seomyeongin.pantry.household.MemberView;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.preference.IngredientPreference.Kind;
import dev.seomyeongin.pantry.preference.PreferenceDtos.HouseholdPreferences;
import dev.seomyeongin.pantry.preference.PreferenceDtos.IngredientRef;
import dev.seomyeongin.pantry.preference.PreferenceDtos.MemberPreferenceView;
import dev.seomyeongin.pantry.preference.PreferenceDtos.PreferenceView;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사람별 알레르기 · 기피 재료. 알레르기는 추천에서 뺄 때, 기피는 경고와 감점에 쓴다.
 * 재료 사전에 연결된 재료만 다룬다 (사전에 없는 이름은 같은 재료인지 알 수 없으므로).
 */
@Service
public class PreferenceService {

    private final IngredientPreferenceRepository preferences;
    private final IngredientService ingredients;
    private final HouseholdMemberRepository members;
    private final Clock clock;

    public PreferenceService(IngredientPreferenceRepository preferences, IngredientService ingredients,
                             HouseholdMemberRepository members, Clock clock) {
        this.preferences = preferences;
        this.ingredients = ingredients;
        this.members = members;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PreferenceView mine(Long userId) {
        List<IngredientRef> allergies = new ArrayList<>();
        List<IngredientRef> avoids = new ArrayList<>();
        for (Object[] r : preferences.findOf(userId)) {
            (kind(r[3]) == Kind.ALLERGY ? allergies : avoids).add(new IngredientRef(id(r[1]), (String) r[2]));
        }
        return new PreferenceView(allergies, avoids);
    }

    /** 내 알레르기 · 기피를 통째로 바꾼다. 한 재료가 양쪽에 있거나 사전에 없는 재료면 400. */
    @Transactional
    public PreferenceView replace(Long userId, List<Long> allergyIds, List<Long> avoidIds) {
        preferences.lockUser(userId);
        Set<Long> allergy = distinct(allergyIds);
        Set<Long> avoid = distinct(avoidIds);
        if (allergy.stream().anyMatch(avoid::contains)) {
            throw ApiException.badRequest("PREFERENCE_CONFLICT", "한 재료를 알레르기와 기피에 함께 넣을 수 없어요");
        }
        Set<Long> all = new LinkedHashSet<>(allergy);
        all.addAll(avoid);
        if (ingredients.getAll(all).size() != all.size()) {
            throw ApiException.badRequest("INGREDIENT_NOT_FOUND", "재료 사전에 없는 재료가 있어요");
        }
        preferences.deleteAllOf(userId);
        var now = clock.instant();
        allergy.forEach(i -> preferences.save(new IngredientPreference(userId, i, Kind.ALLERGY, now)));
        avoid.forEach(i -> preferences.save(new IngredientPreference(userId, i, Kind.AVOID, now)));
        return mine(userId);
    }

    /** 함께 사는 사람들의 것을 읽기 전용으로 보여 주기 위한 구성원별 목록 (선호가 없는 구성원도 포함). */
    @Transactional(readOnly = true)
    public List<MemberPreferenceView> ofMembers(Long householdId) {
        List<MemberView> memberViews = members.findMemberViews(householdId);
        Map<Long, List<List<IngredientRef>>> byUser = new LinkedHashMap<>();
        for (MemberView m : memberViews) {
            byUser.put(m.userId(), List.of(new ArrayList<>(), new ArrayList<>()));
        }
        for (Object[] r : preferences.findOfHousehold(householdId)) {
            byUser.get(id(r[0])).get(kind(r[4]) == Kind.ALLERGY ? 0 : 1)
                    .add(new IngredientRef(id(r[2]), (String) r[3]));
        }
        return memberViews.stream().map(m -> {
            var l = byUser.get(m.userId());
            return new MemberPreferenceView(m.userId(), m.displayName(), l.get(0), l.get(1));
        }).toList();
    }

    /** 가구 구성원 전원의 알레르기 · 기피를 재료 기준으로 합친다 (합집합). 다른 가구 사람은 들어오지 않는다. */
    @Transactional(readOnly = true)
    public HouseholdPreferences ofHousehold(Long householdId) {
        Map<Long, List<String>> allergy = new LinkedHashMap<>();
        Map<Long, List<String>> avoid = new LinkedHashMap<>();
        for (Object[] r : preferences.findOfHousehold(householdId)) {
            (kind(r[4]) == Kind.ALLERGY ? allergy : avoid)
                    .computeIfAbsent(id(r[2]), k -> new ArrayList<>()).add((String) r[1]);
        }
        return new HouseholdPreferences(allergy, avoid);
    }

    /** AI에게 "이 재료가 든 요리는 제안하지 말 것"이라고 알릴 가구의 알레르기 재료 이름 (중복 없이, 이름순). */
    @Transactional(readOnly = true)
    public List<String> allergyNames(Long householdId) {
        return preferences.findOfHousehold(householdId).stream()
                .filter(r -> kind(r[4]) == Kind.ALLERGY).map(r -> (String) r[3]).distinct().sorted().toList();
    }

    private static Set<Long> distinct(List<Long> ids) {
        if (ids.stream().anyMatch(Objects::isNull)) {
            throw ApiException.badRequest("INGREDIENT_NOT_FOUND", "재료 id가 비어 있어요");
        }
        return new LinkedHashSet<>(ids);
    }

    private static Long id(Object o) {
        return ((Number) o).longValue();
    }

    private static Kind kind(Object o) {
        return Kind.valueOf((String) o);
    }
}
