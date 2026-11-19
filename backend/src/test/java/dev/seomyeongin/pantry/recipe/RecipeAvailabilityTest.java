package dev.seomyeongin.pantry.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RecipeAvailabilityTest {

    private static final BigDecimal ONE = BigDecimal.ONE;
    private final Ingredient pork = new Ingredient("돼지고기", "육류", UnitType.WEIGHT, 3, Instant.EPOCH);
    private final Ingredient soy = new Ingredient("간장", "조미료", UnitType.VOLUME, 365, Instant.EPOCH);
    private final Ingredient paste = new Ingredient("고추장", "조미료", UnitType.WEIGHT, 365, Instant.EPOCH);

    @Test
    void 충분하면_있음_모자라면_모자란_양_없으면_필요한_양() {
        assertThat(eval("200", "g", pork, "500", ONE).status()).isEqualTo(Availability.HAVE);

        var shortage = eval("200", "g", pork, "50", ONE);
        assertThat(shortage.status()).isEqualTo(Availability.SHORT);
        assertThat(shortage.short_()).isEqualByComparingTo("150");

        var missing = eval("0.3", "kg", pork, null, ONE);
        assertThat(missing.status()).isEqualTo(Availability.MISSING);
        assertThat(missing.short_()).isEqualByComparingTo("300");
    }

    @Test
    void 인분을_늘리면_필요한_양도_늘어난다() {
        var r = eval("200", "g", pork, "300", new BigDecimal("2"));
        assertThat(r.status()).isEqualTo(Availability.SHORT);
        assertThat(r.need()).isEqualByComparingTo("400");
    }

    @Test
    void 큰술은_부피_재료만_ml로_바꾸고_무게_재료는_있는지만_본다() {
        assertThat(eval("2", "큰술", soy, "20", ONE).short_()).isEqualByComparingTo("10"); // 30ml 필요
        assertThat(eval("1", "큰술", paste, "100", ONE).status()).isEqualTo(Availability.HAVE);
        var none = eval("1", "큰술", paste, null, ONE);
        assertThat(none.status()).isEqualTo(Availability.MISSING);
        assertThat(none.short_()).isNull(); // 몇 g이 모자란지는 지어내지 않는다
    }

    @Test
    void 약간은_있는지만_보고_사전에_없으면_판단하지_않는다() {
        assertThat(eval(null, "약간", soy, "1", ONE).status()).isEqualTo(Availability.HAVE);
        assertThat(eval("1", "큰술", null, "100", ONE).status()).isEqualTo(Availability.UNKNOWN);
    }

    @Test
    void 레시피_단위_정리() {
        assertThat(RecipeUnits.normalize("모")).isEqualTo("개");
        assertThat(RecipeUnits.normalize("큰술")).isEqualTo("큰술");
        assertThat(RecipeUnits.normalize("KG")).isEqualTo("kg");
        assertThat(RecipeUnits.normalize("주먹")).isNull();
        assertThat(RecipeUnits.toBase(new BigDecimal("1"), "컵", UnitType.VOLUME)).isEqualByComparingTo("200");
        assertThat(RecipeUnits.toBase(new BigDecimal("1"), "개", UnitType.WEIGHT)).isNull();
    }

    private static RecipeAvailability.Result eval(String qty, String unit, Ingredient ing, String have, BigDecimal scale) {
        return RecipeAvailability.evaluate(qty == null ? null : new BigDecimal(qty), unit, ing,
                have == null ? null : new BigDecimal(have), scale);
    }
}
