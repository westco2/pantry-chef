package dev.seomyeongin.pantry.pantry;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.common.Quantities;
import dev.seomyeongin.pantry.ingredient.Ingredient;
import dev.seomyeongin.pantry.ingredient.IngredientService;
import dev.seomyeongin.pantry.ingredient.Unit;
import dev.seomyeongin.pantry.pantry.PantryDtos.AddLotRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.AdjustRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.ConsumeRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.DiscardRequest;
import dev.seomyeongin.pantry.pantry.PantryDtos.LotResponse;
import dev.seomyeongin.pantry.pantry.PantryDtos.PantryItem;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PantryService {

    /** 잘못 누른 것을 되돌릴 수 있는 시간. 오래된 기록까지 바꾸면 통계가 뒤늦게 흔들린다. */
    public static final Duration CANCEL_WINDOW = Duration.ofHours(24);

    private final PantryLotRepository lots;
    private final PantryEventRepository events;
    private final IngredientService ingredients;
    private final Clock clock;

    public PantryService(PantryLotRepository lots, PantryEventRepository events,
                         IngredientService ingredients, Clock clock) {
        this.lots = lots;
        this.events = events;
        this.ingredients = ingredients;
        this.clock = clock;
    }

    /** 재료별 합계. 유통기한이 가까운 재료가 위로 온다. */
    @Transactional(readOnly = true)
    public List<PantryItem> list(Long householdId) {
        Map<Long, List<PantryLot>> byIngredient = new LinkedHashMap<>();
        for (PantryLot lot : lots.findActiveWithIngredient(householdId)) { // 이미 유통기한 순
            byIngredient.computeIfAbsent(lot.getIngredient().getId(), k -> new java.util.ArrayList<>()).add(lot);
        }
        return byIngredient.values().stream().map(group -> {
            Ingredient ing = group.get(0).getIngredient();
            BigDecimal total = group.stream().map(PantryLot::getQtyRemaining).reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate nearest = group.get(0).getExpiresAt();
            return new PantryItem(ing.getId(), ing.getCanonicalName(), ing.getCategory(), Quantities.clean(total),
                    ing.getUnitType().baseUnit(), nearest, daysLeft(nearest),
                    group.stream().map(this::toResponse).toList());
        }).toList();
    }

    /** 재료별로 지금 남은 양 (기본 단위). 레시피와 비교할 때 쓴다. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> totalsByIngredient(Long householdId) {
        Map<Long, BigDecimal> totals = new java.util.HashMap<>();
        for (Object[] row : lots.sumActiveByIngredient(householdId)) {
            totals.put((Long) row[0], (BigDecimal) row[1]);
        }
        return totals;
    }

    /** 이 재료들의 남은 묶음, 차감 순서대로. 요리하기에서 쓴다. */
    @Transactional(readOnly = true)
    public List<PantryLot> activeLotsFifo(Long householdId, java.util.Collection<Long> ingredientIds) {
        return ingredientIds.isEmpty() ? List.of() : lots.findActiveFifo(householdId, ingredientIds);
    }

    /** 요리로 쓴 양. 호출한 쪽 트랜잭션에서 묶음 version 충돌을 함께 드러낸다. */
    @Transactional
    public void consumeForCook(Long userId, PantryLot lot, BigDecimal amount, Long cookLogId) {
        lot.consume(amount, clock.instant());
        events.save(PantryEvent.cooked(lot.getId(), userId, amount, cookLogId, clock.instant()));
    }

    /** within일 안에 유통기한이 끝나는 재료 → 가장 가까운 남은 날 수 (이미 지난 것 포함). */
    @Transactional(readOnly = true)
    public Map<Long, Integer> expiringWithin(Long householdId, int within) {
        Map<Long, Integer> result = new java.util.HashMap<>();
        for (PantryLot lot : lots.findActiveWithIngredient(householdId)) {
            Integer days = daysLeft(lot.getExpiresAt());
            if (days != null && days <= within) result.merge(lot.getIngredient().getId(), days, Math::min);
        }
        return result;
    }

    @Transactional
    public LotResponse addLot(Long userId, Long householdId, AddLotRequest req) {
        Ingredient ingredient = ingredients.get(req.ingredientId());
        BigDecimal qty = req.unit().toBase(req.qty(), ingredient.getUnitType());
        LocalDate purchasedAt = req.purchasedAt() != null ? req.purchasedAt() : LocalDate.now(clock);
        LocalDate expiresAt = req.expiresAt();
        if (expiresAt == null && ingredient.getDefaultShelfLifeDays() != null) {
            expiresAt = purchasedAt.plusDays(ingredient.getDefaultShelfLifeDays());
        }
        PantryLot lot = lots.save(new PantryLot(householdId, ingredient, userId, qty, purchasedAt, expiresAt,
                PantryLot.Source.MANUAL, clock.instant()));
        events.save(new PantryEvent(lot.getId(), userId, PantryEvent.Type.ADD, qty, null, clock.instant()));
        return toResponse(lot);
    }

    /** 영수증 확정. 수량은 이미 기본 단위로 바꾼 값. 호출한 쪽의 트랜잭션에 함께 들어간다. */
    @Transactional
    public PantryLot addFromReceipt(Long userId, Long householdId, Ingredient ingredient, BigDecimal baseQty,
                                    LocalDate purchasedAt, LocalDate expiresAt, Long receiptLineId) {
        PantryLot lot = lots.save(PantryLot.fromReceipt(householdId, ingredient, userId, baseQty, purchasedAt,
                expiresAt, receiptLineId, clock.instant()));
        events.save(new PantryEvent(lot.getId(), userId, PantryEvent.Type.ADD, baseQty, "영수증", clock.instant()));
        return lot;
    }

    @Transactional
    public LotResponse consume(Long userId, Long householdId, Long lotId, ConsumeRequest req) {
        PantryLot lot = find(householdId, lotId);
        BigDecimal amount = req.unit().toBase(req.qty(), lot.getIngredient().getUnitType());
        lot.consume(amount, clock.instant());
        events.save(new PantryEvent(lot.getId(), userId, PantryEvent.Type.CONSUME, amount.negate(), null,
                clock.instant()));
        lots.flush(); // 동시 수정(version 충돌)을 여기서 드러낸다
        return toResponse(lot);
    }

    @Transactional
    public LotResponse discard(Long userId, Long householdId, Long lotId, DiscardRequest req) {
        PantryLot lot = find(householdId, lotId);
        BigDecimal amount = toBaseOrNull(req.qty(), req.unit(), lot);
        BigDecimal discarded = lot.discard(amount, clock.instant());
        events.save(new PantryEvent(lot.getId(), userId, PantryEvent.Type.DISCARD, discarded.negate(),
                req.reason(), clock.instant()));
        lots.flush();
        return toResponse(lot);
    }

    @Transactional
    public LotResponse adjust(Long userId, Long householdId, Long lotId, AdjustRequest req) {
        PantryLot lot = find(householdId, lotId);
        BigDecimal newRemaining = toBaseOrNull(req.qtyRemaining(), req.unit(), lot);
        BigDecimal delta = lot.adjust(newRemaining, req.expiresAt(), clock.instant());
        if (delta.signum() != 0) {
            events.save(new PantryEvent(lot.getId(), userId, PantryEvent.Type.ADJUST, delta, null, clock.instant()));
        }
        lots.flush();
        return toResponse(lot);
    }

    /** 직접 사용 · 버림을 취소한다. 요리에서 나온 사용은 요리 단위로만 취소할 수 있다. */
    @Transactional
    public LotResponse cancel(Long userId, Long householdId, Long eventId) {
        PantryEvent event = events.findForCancel(eventId, householdId)
                .orElseThrow(() -> ApiException.notFound("EVENT_NOT_FOUND", "기록을 찾을 수 없어요"));
        if (event.getType() != PantryEvent.Type.CONSUME && event.getType() != PantryEvent.Type.DISCARD) {
            throw ApiException.badRequest("CANCEL_NOT_ALLOWED", "사용 · 버리기만 취소할 수 있어요");
        }
        if (event.getCookLogId() != null) {
            throw ApiException.badRequest("USE_COOK_CANCEL", "요리에서 쓴 재료는 요리 기록에서 취소해 주세요");
        }
        requireCancelable(event.getCanceledAt(), event.getCreatedAt());
        PantryLot lot = undo(userId, event);
        lots.flush(); // 동시 수정(version 충돌)을 여기서 드러낸다
        return toResponse(lot);
    }

    /** 요리 기록이 남긴 모든 사용을 되돌린다. 호출한 쪽(CookService) 트랜잭션에 함께 들어가 전부 아니면 전무. */
    @Transactional
    public void cancelCookEvents(Long userId, Long cookLogId) {
        for (PantryEvent event : events.findByCookLogId(cookLogId)) {
            if (event.getCanceledAt() == null) undo(userId, event);
        }
        lots.flush();
    }

    /** 취소 가능한지: 아직 취소되지 않았고, 원래 기록 시각으로부터 24시간 이내. */
    public void requireCancelable(Instant canceledAt, Instant recordedAt) {
        if (canceledAt != null) throw ApiException.conflict("ALREADY_CANCELED", "이미 취소한 기록이에요");
        if (!isWithinCancelWindow(recordedAt)) {
            throw ApiException.conflict("CANCEL_EXPIRED", "24시간이 지나 취소할 수 없어요");
        }
    }

    public boolean isWithinCancelWindow(Instant recordedAt) {
        return !recordedAt.plus(CANCEL_WINDOW).isBefore(clock.instant());
    }

    private PantryLot undo(Long userId, PantryEvent event) {
        PantryLot lot = lots.findById(event.getLotId()).orElseThrow();
        lot.restore(event.getQtyDelta().negate());
        event.cancel(userId, clock.instant());
        return lot;
    }

    private PantryLot find(Long householdId, Long lotId) {
        return lots.findByIdAndHouseholdId(lotId, householdId)
                .orElseThrow(() -> ApiException.notFound("LOT_NOT_FOUND", "냉장고에서 찾을 수 없어요"));
    }

    /** 수량과 단위는 둘 다 있거나 둘 다 없어야 한다. */
    private static BigDecimal toBaseOrNull(BigDecimal qty, Unit unit, PantryLot lot) {
        if (qty == null && unit == null) return null;
        if (qty == null || unit == null) {
            throw ApiException.badRequest("QTY_UNIT_PAIR", "수량과 단위를 함께 입력해 주세요");
        }
        return unit.toBase(qty, lot.getIngredient().getUnitType());
    }

    private Integer daysLeft(LocalDate expiresAt) {
        return expiresAt == null ? null : (int) ChronoUnit.DAYS.between(LocalDate.now(clock), expiresAt);
    }

    private LotResponse toResponse(PantryLot lot) {
        Ingredient ing = lot.getIngredient();
        return new LotResponse(lot.getId(), ing.getId(), ing.getCanonicalName(), Quantities.clean(lot.getQtyInitial()),
                Quantities.clean(lot.getQtyRemaining()), ing.getUnitType().baseUnit(), lot.getPurchasedAt(),
                lot.getExpiresAt(), daysLeft(lot.getExpiresAt()), lot.getStatus(), lot.getSource());
    }
}
