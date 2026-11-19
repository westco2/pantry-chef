package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.ingredient.UnitType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * 모델이 읽은 영수증 → 품목별 제안. 재료 사전 연결, 수량 · 단위 계산, 유통기한은 모두 코드가 정한다.
 * DB 없이 테스트할 수 있도록 재료 찾기는 함수로 받는다.
 */
final class ReceiptSuggester {

    /** 이보다 오래된 날짜는 잘못 읽은 것으로 본다. */
    private static final int MAX_RECEIPT_AGE_DAYS = 60;

    private final Function<String, Optional<Ingredient>> findIngredient;

    ReceiptSuggester(Function<String, Optional<Ingredient>> findIngredient) {
        this.findIngredient = findIngredient;
    }

    record Result(String storeName, LocalDate purchasedAt, Integer totalAmount, List<ReceiptLine> lines) {}

    Result suggest(ReceiptPrompt.Parsed parsed, LocalDate today) {
        LocalDate purchasedAt = sanitizeDate(parsed.purchasedAt(), today);
        List<ReceiptLine> lines = new ArrayList<>();
        int lineNo = 1;
        for (ReceiptPrompt.Item item : parsed.items()) {
            if (item == null || item.rawName() == null || item.rawName().isBlank()) continue;
            lines.add(toLine(lineNo++, item, purchasedAt));
        }
        Integer total = parsed.totalAmount() != null && parsed.totalAmount() >= 0 ? parsed.totalAmount() : null;
        return new Result(trimToNull(parsed.storeName()), purchasedAt, total, lines);
    }

    private ReceiptLine toLine(int lineNo, ReceiptPrompt.Item item, LocalDate purchasedAt) {
        String rawName = item.rawName().trim();
        BigDecimal count = positiveOr(item.qty(), BigDecimal.ONE);
        boolean isIngredient = Boolean.TRUE.equals(item.isIngredient());
        String aiName = isIngredient ? trimToNull(item.ingredientName()) : null;

        Optional<Ingredient> ingredient = Optional.empty();
        if (isIngredient) {
            ingredient = (aiName == null ? Optional.<Ingredient>empty() : findIngredient.apply(aiName))
                    .or(() -> findIngredient.apply(rawName));
        }

        // "깐마늘 200g" × 2 → 400 g. 용량이 없으면 산 개수를 "개"로.
        Unit unit = parseUnit(item.unit());
        BigDecimal perItem = positiveOr(item.amountPerItem(), null);
        BigDecimal qty;
        if (perItem != null && unit != null) {
            qty = perItem.multiply(count);
        } else {
            qty = count;
            unit = Unit.EA;
        }
        // 사전에서 개수로 세는 재료인데 무게 · 부피로 읽혔으면 산 개수를 쓴다.
        // 실제 모델로 돌려 보니 "두부 300g" × 2 → 600 g, "당근 1kg" → 1 kg이 단위 불일치로 막혔다.
        if (ingredient.isPresent() && ingredient.get().getUnitType() == UnitType.COUNT
                && unit.type() != UnitType.COUNT) {
            qty = count;
            unit = Unit.EA;
        }

        LocalDate expiresAt = ingredient
                .map(Ingredient::getDefaultShelfLifeDays)
                .map(purchasedAt::plusDays)
                .orElse(null);
        Integer price = item.price() != null && item.price() >= 0 ? item.price() : null;

        return ReceiptLine.fromSuggestion(lineNo, rawName, count, price, isIngredient, aiName,
                ingredient.map(Ingredient::getId).orElse(null),
                isIngredient ? qty : null, isIngredient ? unit : null, expiresAt);
    }

    /** 날짜를 못 읽었거나 미래 · 너무 오래된 날짜면 올린 날로 본다. */
    static LocalDate sanitizeDate(String raw, LocalDate today) {
        if (raw == null) return today;
        try {
            LocalDate d = LocalDate.parse(raw.trim());
            if (d.isAfter(today) || d.isBefore(today.minusDays(MAX_RECEIPT_AGE_DAYS))) return today;
            return d;
        } catch (DateTimeParseException e) {
            return today;
        }
    }

    private static Unit parseUnit(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Unit.from(raw);
        } catch (ApiException e) {
            return null;
        }
    }

    private static BigDecimal positiveOr(BigDecimal value, BigDecimal fallback) {
        return value != null && value.signum() > 0 ? value : fallback;
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
