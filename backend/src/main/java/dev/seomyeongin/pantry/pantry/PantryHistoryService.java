package dev.seomyeongin.pantry.pantry;

import dev.seomyeongin.pantry.common.Quantities;
import dev.seomyeongin.pantry.ingredient.UnitType;
import dev.seomyeongin.pantry.pantry.PantryDtos.HistoryEntry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 냉장고 화면의 '최근 기록'. 읽기만 하므로 집계처럼 SQL로 바로 읽는다. */
@Service
public class PantryHistoryService {

    static final int DEFAULT_LIMIT = 30;
    static final int MAX_LIMIT = 100;

    private final JdbcClient jdbc;
    private final PantryService pantry;

    public PantryHistoryService(JdbcClient jdbc, PantryService pantry) {
        this.jdbc = jdbc;
        this.pantry = pantry;
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> recent(Long householdId, int limit) {
        int n = limit < 1 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        return jdbc.sql("""
                SELECT * FROM (
                    SELECT e.type AS kind, e.id AS id, i.canonical_name AS ingredient_name, i.unit_type AS unit_type,
                           -e.qty_delta AS qty, e.reason AS reason, NULL AS recipe_name,
                           u.display_name AS user_name, e.created_at AS at, e.canceled_at AS canceled_at
                    FROM pantry_event e
                    JOIN pantry_lot l ON l.id = e.lot_id
                    JOIN ingredient i ON i.id = l.ingredient_id
                    JOIN app_user u ON u.id = e.user_id
                    WHERE l.household_id = :h AND e.type IN ('CONSUME', 'DISCARD') AND e.cook_log_id IS NULL
                    UNION ALL
                    SELECT 'COOK', c.id, NULL, NULL, NULL, NULL, r.name, u.display_name, c.cooked_at, c.canceled_at
                    FROM cook_log c
                    JOIN recipe r ON r.id = c.recipe_id
                    JOIN app_user u ON u.id = c.user_id
                    WHERE c.household_id = :h
                ) x
                ORDER BY at DESC, id DESC
                LIMIT :n
                """).param("h", householdId).param("n", n)
                .query((rs, row) -> {
                    Instant at = rs.getTimestamp("at").toInstant();
                    Timestamp canceled = rs.getTimestamp("canceled_at");
                    String unitType = rs.getString("unit_type");
                    return new HistoryEntry(rs.getString("kind"), rs.getLong("id"), rs.getString("ingredient_name"),
                            unitType == null ? null : Quantities.clean(rs.getBigDecimal("qty")),
                            unitType == null ? null : UnitType.valueOf(unitType).baseUnit(), rs.getString("reason"),
                            rs.getString("recipe_name"), rs.getString("user_name"), at,
                            canceled == null ? null : canceled.toInstant(),
                            canceled == null && pantry.isWithinCancelWindow(at));
                }).list();
    }
}
