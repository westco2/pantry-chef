package dev.seomyeongin.pantry.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.UnitType;
import dev.seomyeongin.pantry.receipt.CompareScorer.Guess;
import dev.seomyeongin.pantry.receipt.CompareScorer.Truth;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CompareScorerTest {

    private final Map<Long, Ingredient> ings = Map.of(1L, ing(1L, UnitType.VOLUME), 2L, ing(2L, UnitType.COUNT));

    @Test
    void 단위를_바꿔서라도_같은_양이면_맞힌_것() {
        var s = CompareScorer.score(
                List.of(new Truth("서울우유 1L", 1L, bd("1"), "l")),
                List.of(new Guess("서울우유 1L", true, 1L, bd("1000"), "ml")), ings);
        assertThat(s.fullyCorrect()).isEqualTo(1);
        assertThat(s.accuracy()).isEqualTo(1.0);
    }

    @Test
    void 줄을_못_찾거나_재료_양이_틀리면_따로_센다() {
        var s = CompareScorer.score(List.of(
                        new Truth("서울우유 1L", 1L, bd("1"), "l"),
                        new Truth("대파 1단", 2L, bd("1"), "개"),
                        new Truth("계란 30구", 2L, bd("30"), "개")),
                List.of(
                        new Guess("서울우유1L", true, 1L, bd("2"), "l"),   // 공백만 다름 → 찾음, 양 틀림
                        new Guess("국산 대파 1단", true, 9L, bd("1"), "개"), // 포함 관계로 찾음, 재료 틀림
                        new Guess("비닐봉투", false, null, null, null)), ings);
        assertThat(s.truthLines()).isEqualTo(3);
        assertThat(s.found()).isEqualTo(2);
        assertThat(s.ingredientCorrect()).isEqualTo(1);
        assertThat(s.qtyCorrect()).isEqualTo(1);
        assertThat(s.fullyCorrect()).isEqualTo(0);
        assertThat(s.accuracy()).isEqualTo(0.0);
    }

    @Test
    void 모델_한_줄은_정답_한_줄에만_쓴다() {
        var s = CompareScorer.score(List.of(
                        new Truth("계란", 2L, bd("10"), "개"),
                        new Truth("계란", 2L, bd("10"), "개")),
                List.of(new Guess("계란", true, 2L, bd("10"), "개")), ings);
        assertThat(s.found()).isEqualTo(1);
        assertThat(s.accuracy()).isEqualTo(0.5);
    }

    private static Ingredient ing(long id, UnitType type) {
        Ingredient i = new Ingredient("x" + id, "t", type, 1, Instant.EPOCH);
        ReflectionTestUtils.setField(i, "id", id);
        return i;
    }

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }
}
