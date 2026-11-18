package dev.seomyeongin.pantry.ingredient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.seomyeongin.pantry.common.ApiException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class UnitTest {

    @Test
    void 같은_종류_단위는_기본_단위로_바꾼다() {
        assertThat(Unit.KG.toBase(new BigDecimal("1.5"), UnitType.WEIGHT)).isEqualByComparingTo("1500");
        assertThat(Unit.L.toBase(new BigDecimal("0.5"), UnitType.VOLUME)).isEqualByComparingTo("500");
        assertThat(Unit.G.toBase(new BigDecimal("200"), UnitType.WEIGHT)).isEqualByComparingTo("200");
    }

    @Test
    void 종류가_다르면_거부한다() {
        assertThatThrownBy(() -> Unit.EA.toBase(BigDecimal.ONE, UnitType.WEIGHT))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("g");
    }

    @Test
    void 단_팩_봉지는_개로_읽는다() {
        assertThat(Unit.from("단")).isEqualTo(Unit.EA);
        assertThat(Unit.from(" KG ")).isEqualTo(Unit.KG);
        assertThatThrownBy(() -> Unit.from("컵")).isInstanceOf(ApiException.class);
    }
}
