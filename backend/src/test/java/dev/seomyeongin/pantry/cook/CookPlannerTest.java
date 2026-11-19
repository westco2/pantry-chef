package dev.seomyeongin.pantry.cook;

import static org.assertj.core.api.Assertions.assertThat;

import dev.seomyeongin.pantry.cook.CookPlanner.Kind;
import dev.seomyeongin.pantry.cook.CookPlanner.Lot;
import dev.seomyeongin.pantry.cook.CookPlanner.Need;
import dev.seomyeongin.pantry.cook.CookPlanner.Step;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CookPlannerTest {

    private static final long PORK = 1L;
    private final Lot soon = new Lot(10L, PORK, bd("150"), LocalDate.of(2026, 11, 20));
    private final Lot later = new Lot(11L, PORK, bd("500"), LocalDate.of(2026, 11, 25));
    private final Map<Long, List<Lot>> fridge = Map.of(PORK, List.of(soon, later));

    @Test
    void 유통기한이_가까운_묶음부터_다_쓰고_다음_묶음으로() {
        Step s = plan(new Need(1L, "돼지고기", PORK, bd("200"))).get(0);
        assertThat(s.kind()).isEqualTo(Kind.DEDUCT);
        assertThat(s.takes()).extracting(CookPlanner.Take::lotId).containsExactly(10L, 11L);
        assertThat(s.takes().get(0).amount()).isEqualByComparingTo("150");
        assertThat(s.takes().get(0).usesUp()).isTrue();
        assertThat(s.takes().get(1).amount()).isEqualByComparingTo("50");
        assertThat(s.takes().get(1).usesUp()).isFalse();
        assertThat(s.shortage()).isEqualByComparingTo("0");
    }

    @Test
    void 같은_재료가_두_줄이면_앞_줄이_쓴_만큼_빼고_나눠_쓴다() {
        List<Step> steps = plan(new Need(1L, "돼지고기", PORK, bd("600")), new Need(2L, "돼지고기(고명)", PORK, bd("100")));
        assertThat(steps.get(0).shortage()).isEqualByComparingTo("0");
        assertThat(steps.get(1).shortage()).isEqualByComparingTo("50"); // 650 중 600을 이미 씀
        assertThat(steps.get(1).takes()).hasSize(1);
        assertThat(steps.get(1).takes().get(0).amount()).isEqualByComparingTo("50");
    }

    @Test
    void 없으면_모자란_양만_남기고_양을_모르거나_사전에_없거나_뺀_줄은_건드리지_않는다() {
        List<Step> steps = CookPlanner.plan(List.of(
                new Need(1L, "두부", 2L, bd("1")),
                new Need(2L, "소금", 3L, null),
                new Need(3L, "고춧가루", null, bd("15")),
                new Need(4L, "돼지고기", PORK, bd("100"))), fridge, Set.of(4L));
        assertThat(steps.get(0).kind()).isEqualTo(Kind.DEDUCT);
        assertThat(steps.get(0).shortage()).isEqualByComparingTo("1");
        assertThat(steps.get(0).takes()).isEmpty();
        assertThat(steps.get(1).kind()).isEqualTo(Kind.MANUAL);
        assertThat(steps.get(2).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(steps.get(3).kind()).isEqualTo(Kind.SKIPPED);
        assertThat(steps.get(3).takes()).isEmpty();
    }

    private List<Step> plan(Need... needs) {
        return CookPlanner.plan(List.of(needs), fridge, Set.of());
    }

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }
}
