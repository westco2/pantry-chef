package dev.seomyeongin.pantry.ingredient;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.IngredientDtos.CreateRequest;
import dev.seomyeongin.pantry.ingredient.IngredientDtos.IngredientResponse;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IngredientService {

    private final IngredientRepository ingredients;
    private final IngredientAliasRepository aliases;
    private final Clock clock;

    public IngredientService(IngredientRepository ingredients, IngredientAliasRepository aliases, Clock clock) {
        this.ingredients = ingredients;
        this.aliases = aliases;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<IngredientResponse> search(String q) {
        String normalized = IngredientNames.normalize(q);
        if (normalized.isEmpty()) return List.of();
        String pattern = "%" + escapeLike(normalized) + "%";
        return toResponses(ingredients.search(normalized, pattern));
    }

    @Transactional
    public IngredientResponse create(CreateRequest req) {
        String name = req.name().trim();
        ingredients.findByExactName(IngredientNames.normalize(name)).ifPresent(existing -> {
            throw duplicate(existing);
        });
        Ingredient saved = ingredients.save(new Ingredient(name, req.category().trim(), req.unitType(),
                req.defaultShelfLifeDays(), clock.instant()));
        return toResponses(List.of(saved)).get(0);
    }

    @Transactional
    public IngredientResponse addAlias(Long ingredientId, String alias, IngredientAlias.Source source) {
        Ingredient ingredient = get(ingredientId);
        String normalized = IngredientNames.normalize(alias);
        Optional<Ingredient> existing = ingredients.findByExactName(normalized);
        if (existing.isEmpty()) {
            aliases.save(new IngredientAlias(ingredientId, normalized, source, clock.instant()));
        } else if (!existing.get().getId().equals(ingredientId)) {
            throw duplicate(existing.get()); // 다른 재료의 이름이나 별칭
        } // 같은 재료에 이미 연결된 이름이면 그대로 둔다
        return toResponses(List.of(ingredient)).get(0);
    }

    @Transactional(readOnly = true)
    public Ingredient get(Long id) {
        return ingredients.findById(id)
                .orElseThrow(() -> ApiException.notFound("INGREDIENT_NOT_FOUND", "재료를 찾을 수 없어요"));
    }

    /** 이름이나 별칭이 정확히 같은 재료 (공백 · 대소문자 · 전각 무시). */
    @Transactional(readOnly = true)
    public Optional<Ingredient> findByName(String name) {
        String normalized = IngredientNames.normalize(name);
        return normalized.isEmpty() ? Optional.empty() : ingredients.findByExactName(normalized);
    }

    @Transactional(readOnly = true)
    public Map<Long, Ingredient> getAll(Collection<Long> ids) {
        return ingredients.findAllById(ids).stream().collect(Collectors.toMap(Ingredient::getId, i -> i));
    }

    private List<IngredientResponse> toResponses(List<Ingredient> list) {
        Map<Long, List<String>> aliasMap = aliases.findByIngredientIdIn(list.stream().map(Ingredient::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(IngredientAlias::getIngredientId,
                        Collectors.mapping(IngredientAlias::getAliasNormalized, Collectors.toList())));
        return list.stream()
                .map(i -> new IngredientResponse(i.getId(), i.getCanonicalName(), i.getCategory(), i.getUnitType(),
                        i.getUnitType().baseUnit(), i.getDefaultShelfLifeDays(),
                        aliasMap.getOrDefault(i.getId(), List.of()).stream().sorted().toList()))
                .toList();
    }

    private static ApiException duplicate(Ingredient existing) {
        return ApiException.conflict("INGREDIENT_EXISTS",
                "이미 있는 재료예요: " + existing.getCanonicalName() + " (id " + existing.getId() + ")");
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
