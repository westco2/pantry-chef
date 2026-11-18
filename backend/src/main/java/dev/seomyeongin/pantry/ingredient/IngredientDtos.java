package dev.seomyeongin.pantry.ingredient;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class IngredientDtos {
    private IngredientDtos() {}

    public record CreateRequest(
            @NotBlank @Size(max = 50) String name,
            @NotBlank @Size(max = 20) String category,
            @NotNull UnitType unitType,
            @Positive Integer defaultShelfLifeDays) {}

    public record AliasRequest(@NotBlank @Size(max = 80) String alias) {}

    public record IngredientResponse(Long id, String name, String category, UnitType unitType, Unit baseUnit,
                                     Integer defaultShelfLifeDays, List<String> aliases) {}
}
