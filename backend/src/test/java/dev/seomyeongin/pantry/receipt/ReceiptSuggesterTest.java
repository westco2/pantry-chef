package dev.seomyeongin.pantry.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.ingredient.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ReceiptSuggesterTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 19);

    private final Ingredient garlic = ingredient(3L, "마늘", UnitType.WEIGHT, 30);
    private final Ingredient egg = ingredient(10L, "계란", UnitType.COUNT, 21);
    private final Ingredient tofu = ingredient(9L, "두부", UnitType.COUNT, 5);
    private final Map<String, Ingredient> dictionary = Map.of("마늘", garlic, "계란", egg, "달걀", egg, "두부", tofu);
    private final ReceiptSuggester suggester = new ReceiptSuggester(name -> Optional.ofNullable(dictionary.get(name)));

    @Test
    void 개당_용량과_개수를_곱한다() {
        ReceiptLine line = only(item("깐마늘 200g", "2", true, "마늘", "200", "g"));
        assertThat(line.getAiQty()).isEqualByComparingTo("400");
        assertThat(line.getAiUnit()).isEqualTo("g");
        assertThat(line.getAiIngredientId()).isEqualTo(3L);
    }

    @Test
    void 개수로_세는_재료가_무게로_읽히면_산_개수로() {
        ReceiptLine line = only(item("풀무원 두부 300g", "2", true, "두부", "300", "g"));
        assertThat(line.getAiQty()).isEqualByComparingTo("2");
        assertThat(line.getAiUnit()).isEqualTo("개");
    }

    @Test
    void 용량이_없거나_모르는_단위면_산_개수를_개로() {
        assertThat(only(item("양파 1망", "1", true, "양파", null, null)).getAiUnit()).isEqualTo("개");
        ReceiptLine cup = only(item("요거트", "3", true, "요거트", "1", "컵"));
        assertThat(cup.getAiQty()).isEqualByComparingTo("3");
        assertThat(cup.getAiUnit()).isEqualTo("개");
    }

    @Test
    void 재료_이름으로_못_찾으면_원문_이름으로_찾는다() {
        ReceiptLine line = only(item("달걀", "1", true, "유정란", "30", "개"));
        assertThat(line.getAiIngredientId()).isEqualTo(10L);
        assertThat(line.getAiName()).isEqualTo("유정란"); // 확정할 때 별칭 후보
    }

    @Test
    void 사전에_없으면_재료는_비우고_유통기한도_비운다() {
        ReceiptLine line = only(item("한돈 삼겹살", "1", true, "삼겹살", "600", "g"));
        assertThat(line.getAiIngredientId()).isNull();
        assertThat(line.getAiExpiresAt()).isNull();
        assertThat(line.isExcluded()).isFalse();
    }

    @Test
    void 재료가_아니면_빼_두고_수량을_제안하지_않는다() {
        ReceiptLine line = only(item("비닐봉투", "1", false, "봉투", null, null));
        assertThat(line.isExcluded()).isTrue();
        assertThat(line.getAiName()).isNull();
        assertThat(line.getAiQty()).isNull();
    }

    @Test
    void 유통기한은_구매일에_재료_기본_기한을_더한다() {
        var parsed = new ReceiptPrompt.Parsed("마트", "2026-11-10", 1000, List.of(item("마늘", "1", true, "마늘", "1", "kg")));
        ReceiptSuggester.Result result = suggester.suggest(parsed, TODAY);
        assertThat(result.purchasedAt()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(result.lines().get(0).getAiExpiresAt()).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void 날짜를_못_읽었거나_미래_너무_오래된_날짜면_오늘() {
        assertThat(ReceiptSuggester.sanitizeDate(null, TODAY)).isEqualTo(TODAY);
        assertThat(ReceiptSuggester.sanitizeDate("2026.11.18", TODAY)).isEqualTo(TODAY);
        assertThat(ReceiptSuggester.sanitizeDate("2026-12-01", TODAY)).isEqualTo(TODAY);
        assertThat(ReceiptSuggester.sanitizeDate("2025-11-18", TODAY)).isEqualTo(TODAY);
        assertThat(ReceiptSuggester.sanitizeDate("2026-11-18", TODAY)).isEqualTo(LocalDate.of(2026, 11, 18));
    }

    @Test
    void 이름이_빈_줄은_버리고_줄번호는_이어진다() {
        var parsed = new ReceiptPrompt.Parsed(null, null, null, List.of(
                item(" ", "1", true, "x", null, null), item("마늘", "1", true, "마늘", null, null),
                item("계란", "1", true, "계란", null, null)));
        List<ReceiptLine> lines = suggester.suggest(parsed, TODAY).lines();
        assertThat(lines).extracting(ReceiptLine::getLineNo).containsExactly(1, 2);
    }

    @Test
    void 확정할_때_AI_제안과_다른_줄만_고친_것으로_센다() {
        ReceiptLine same = only(item("계란", "1", true, "계란", "30", "개"));
        assertThat(same.markEdited()).isFalse();

        ReceiptLine qtyChanged = only(item("계란", "1", true, "계란", "30", "개"));
        qtyChanged.changeQty(new BigDecimal("30.000"), null); // 같은 수 (자릿수만 다름)
        assertThat(qtyChanged.markEdited()).isFalse();
        qtyChanged.changeQty(new BigDecimal("10"), null);
        assertThat(qtyChanged.markEdited()).isTrue();

        ReceiptLine bag = only(item("봉투", "1", false, null, null, null));
        assertThat(bag.markEdited()).isFalse();   // AI도 빼고 사람도 뺌
        bag.setExcluded(false);
        assertThat(bag.markEdited()).isTrue();

        assertThat(ReceiptLine.userAdded(9, 3L, BigDecimal.ONE, Unit.KG, null).markEdited()).isTrue();
    }

    @Test
    void 사진은_매직_넘버로_판단한다() {
        assertThat(ReceiptImageStore.detectExtension(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}))
                .isEqualTo("jpg");
        assertThat(ReceiptImageStore.detectExtension(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0}))
                .isEqualTo("png");
        assertThatThrownBy(() -> ReceiptImageStore.detectExtension("<svg></svg>".getBytes()))
                .isInstanceOf(ApiException.class).hasMessageContaining("JPEG");
    }

    private ReceiptLine only(ReceiptPrompt.Item item) {
        return suggester.suggest(new ReceiptPrompt.Parsed(null, null, null, List.of(item)), TODAY).lines().get(0);
    }

    private static ReceiptPrompt.Item item(String raw, String qty, boolean isIngredient, String name,
                                           String amount, String unit) {
        return new ReceiptPrompt.Item(raw, new BigDecimal(qty), null, isIngredient, name,
                amount == null ? null : new BigDecimal(amount), unit);
    }

    private static Ingredient ingredient(long id, String name, UnitType type, int shelfLife) {
        Ingredient i = new Ingredient(name, "테스트", type, shelfLife, Instant.EPOCH);
        ReflectionTestUtils.setField(i, "id", id);
        return i;
    }
}
