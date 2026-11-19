package dev.seomyeongin.pantry.recommend;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.recipe.Availability;
import dev.seomyeongin.pantry.recipe.RecipeDtos.IngredientLine;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RecommendScoreTest {

    @Test
    void 보유율_임박재료_부족수로_점수를_매긴다() {
        // 필수 3개 중 2개 있음, 임박 재료 2개 중 1개(대파)를 씀, 부족 1개
        var r = RecommendScore.score(List.of(
                line(1L, "대파", Availability.HAVE, false),
                line(2L, "계란", Availability.HAVE, false),
                line(3L, "두부", Availability.MISSING, false)), Map.of(1L, "대파", 9L, "우유"));
        assertThat(r.coverage()).isEqualTo(0.667);
        assertThat(r.expiringUsed()).containsExactly("대파");
        assertThat(r.missingNames()).containsExactly("두부");
        assertThat(r.score()).isEqualTo(0.6 * 2 / 3 + 0.3 * 0.5 - 0.1, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void 모자람은_부족으로_세고_확인필요와_없어도_되는_재료는_보유율에서_뺀다() {
        var r = RecommendScore.score(List.of(
                line(1L, "김치", Availability.HAVE, false),
                line(2L, "돼지고기", Availability.SHORT, false),
                line(null, "고춧가루", Availability.UNKNOWN, false),
                line(4L, "양파", Availability.MISSING, true)), Map.of());
        assertThat(r.coverage()).isEqualTo(0.5);      // 김치 · 돼지고기 중 김치
        assertThat(r.missing()).isEqualTo(1);         // 돼지고기(모자람)
        assertThat(r.unknownNames()).containsExactly("고춧가루");
    }

    @Test
    void 모자라도_냉장고에_있는_임박_재료를_쓰면_가산하고_없어도_되는_재료여도_센다() {
        var r = RecommendScore.score(List.of(
                line(1L, "돼지고기", Availability.SHORT, false),
                line(2L, "양파", Availability.HAVE, true)), Map.of(1L, "돼지고기", 2L, "양파"));
        assertThat(r.expiringUsed()).containsExactly("돼지고기", "양파");
    }

    @Test
    void 임박_재료를_쓰는_요리가_같은_보유율의_다른_요리보다_위() {
        Map<Long, String> expiring = Map.of(1L, "대파");
        var usesExpiring = RecommendScore.score(List.of(line(1L, "대파", Availability.HAVE, false)), expiring);
        var other = RecommendScore.score(List.of(line(2L, "계란", Availability.HAVE, false)), expiring);
        assertThat(usesExpiring.score()).isGreaterThan(other.score());
    }

    private static IngredientLine line(Long ingredientId, String name, Availability status, boolean optional) {
        return new IngredientLine(null, name, null, null, optional, ingredientId, ingredientId == null ? null : name,
                null, status, null, null, null);
    }
}
