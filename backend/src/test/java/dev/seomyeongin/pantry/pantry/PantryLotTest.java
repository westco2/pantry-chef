package dev.seomyeongin.pantry.pantry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PantryLotTest {

    private static final Instant NOW = Instant.parse("2026-11-18T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private final Ingredient pork = new Ingredient("돼지고기", "육류", UnitType.WEIGHT, 3, NOW);

    private PantryLot lot(String qty) {
        return new PantryLot(1L, pork, 1L, new BigDecimal(qty), TODAY, TODAY.plusDays(3), PantryLot.Source.MANUAL, NOW);
    }

    @Test
    void 나눠_쓰다가_다_쓰면_USED_UP() {
        PantryLot lot = lot("600");
        lot.consume(new BigDecimal("200"), NOW);
        assertThat(lot.getQtyRemaining()).isEqualByComparingTo("400");
        assertThat(lot.getStatus()).isEqualTo(PantryLot.Status.ACTIVE);

        lot.consume(new BigDecimal("400"), NOW);
        assertThat(lot.getStatus()).isEqualTo(PantryLot.Status.USED_UP);
    }

    @Test
    void 남은_양보다_많이_쓰면_거부하고_수량은_그대로() {
        PantryLot lot = lot("100");
        assertThatThrownBy(() -> lot.consume(new BigDecimal("101"), NOW))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code()).isEqualTo("EXCEEDS_REMAINING");
        assertThat(lot.getQtyRemaining()).isEqualByComparingTo("100");
    }

    @Test
    void 수량_없이_버리면_남은_것_전부를_버린다() {
        PantryLot lot = lot("300");
        lot.consume(new BigDecimal("100"), NOW);
        BigDecimal discarded = lot.discard(null, NOW);
        assertThat(discarded).isEqualByComparingTo("200");
        assertThat(lot.getStatus()).isEqualTo(PantryLot.Status.DISCARDED);
    }

    @Test
    void 닫힌_묶음은_더_바꿀_수_없다() {
        PantryLot lot = lot("100");
        lot.discard(null, NOW);
        assertThatThrownBy(() -> lot.consume(BigDecimal.ONE, NOW))
                .extracting(e -> ((ApiException) e).code()).isEqualTo("LOT_CLOSED");
    }

    @Test
    void 보정하면_바뀐_양을_돌려준다() {
        PantryLot lot = lot("500");
        assertThat(lot.adjust(new BigDecimal("350"), null, NOW)).isEqualByComparingTo("-150");
        assertThat(lot.adjust(null, TODAY.plusDays(5), NOW)).isEqualByComparingTo("0");
        assertThat(lot.getExpiresAt()).isEqualTo(TODAY.plusDays(5));
    }

    @Test
    void 유통기한이_구매일보다_빠르면_거부한다() {
        assertThatThrownBy(() -> new PantryLot(1L, pork, 1L, BigDecimal.TEN, TODAY, TODAY.minusDays(1),
                PantryLot.Source.MANUAL, NOW))
                .extracting(e -> ((ApiException) e).code()).isEqualTo("INVALID_EXPIRY");
    }
}
