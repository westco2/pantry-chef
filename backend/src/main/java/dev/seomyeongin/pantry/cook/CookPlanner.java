package dev.seomyeongin.pantry.cook;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 요리할 때 어느 묶음에서 얼마를 뺄지 정한다. 유통기한이 가까운 묶음부터(FIFO).
 * 미리 보기와 실제 차감이 같은 계산을 쓰도록 순수 함수로 둔다.
 */
final class CookPlanner {
    private CookPlanner() {}

    enum Kind {
        /** 묶음에서 뺀다 */
        DEDUCT,
        /** 양을 알 수 없어 빼지 않는다 (약간, 고추장 1큰술처럼 무게로 바꿀 수 없는 계량) */
        MANUAL,
        /** 재료 사전에 연결되지 않아 냉장고와 이을 수 없다 */
        UNKNOWN,
        /** 사용자가 빼기로 함 (예: 없어도 되는 재료를 안 넣음) */
        SKIPPED
    }

    record Need(Long rowId, String name, Long ingredientId, BigDecimal need) {}

    record Lot(Long id, Long ingredientId, BigDecimal remaining, LocalDate expiresAt) {}

    record Take(Long lotId, BigDecimal amount, LocalDate expiresAt, boolean usesUp) {}

    /** shortage: 냉장고에 없어 빼지 못한 양 (DEDUCT일 때만). */
    record Step(Long rowId, String name, Long ingredientId, Kind kind, BigDecimal need, BigDecimal shortage,
                List<Take> takes) {}

    /**
     * @param lotsFifo 재료별 남은 묶음, 차감 순서대로
     * @param skip     빼기로 한 레시피 재료 줄
     */
    static List<Step> plan(List<Need> needs, Map<Long, List<Lot>> lotsFifo, Set<Long> skip) {
        Map<Long, BigDecimal> remaining = new HashMap<>(); // 같은 재료가 두 줄이면 묶음을 나눠 쓴다
        List<Step> steps = new ArrayList<>();
        for (Need n : needs) {
            if (skip.contains(n.rowId())) {
                steps.add(new Step(n.rowId(), n.name(), n.ingredientId(), Kind.SKIPPED, n.need(), null, List.of()));
            } else if (n.ingredientId() == null) {
                steps.add(new Step(n.rowId(), n.name(), null, Kind.UNKNOWN, null, null, List.of()));
            } else if (n.need() == null) {
                steps.add(new Step(n.rowId(), n.name(), n.ingredientId(), Kind.MANUAL, null, null, List.of()));
            } else {
                BigDecimal left = n.need();
                List<Take> takes = new ArrayList<>();
                for (Lot lot : lotsFifo.getOrDefault(n.ingredientId(), List.of())) {
                    if (left.signum() <= 0) break;
                    BigDecimal available = remaining.getOrDefault(lot.id(), lot.remaining());
                    if (available.signum() <= 0) continue;
                    BigDecimal take = available.min(left);
                    remaining.put(lot.id(), available.subtract(take));
                    takes.add(new Take(lot.id(), take, lot.expiresAt(), take.compareTo(available) == 0));
                    left = left.subtract(take);
                }
                steps.add(new Step(n.rowId(), n.name(), n.ingredientId(), Kind.DEDUCT, n.need(),
                        left.max(BigDecimal.ZERO), takes));
            }
        }
        return steps;
    }
}
