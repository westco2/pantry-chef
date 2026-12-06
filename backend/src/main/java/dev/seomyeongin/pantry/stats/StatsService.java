package dev.seomyeongin.pantry.stats;

import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.common.Quantities;
import dev.seomyeongin.pantry.stats.StatsDtos.AiStats;
import dev.seomyeongin.pantry.stats.StatsDtos.Cooking;
import dev.seomyeongin.pantry.stats.StatsDtos.Discarded;
import dev.seomyeongin.pantry.stats.StatsDtos.HouseholdStats;
import dev.seomyeongin.pantry.stats.StatsDtos.ModelStats;
import dev.seomyeongin.pantry.stats.StatsDtos.Pantry;
import dev.seomyeongin.pantry.stats.StatsDtos.RecipeCount;
import dev.seomyeongin.pantry.stats.StatsDtos.Receipts;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 집계는 JPA 엔티티를 거치지 않고 SQL로 한다. 기간은 한국 날짜 기준 [from, to] (to 포함).
 * 모든 쿼리는 household_id로 묶는다. 취소된 기록(canceled_at)은 세지 않는다.
 */
@Service
public class StatsService {

    private static final int MAX_DAYS = 366;

    private final JdbcClient jdbc;
    private final Clock clock;

    public StatsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record Range(LocalDate from, LocalDate to, Timestamp start, Timestamp end) {}

    Range range(LocalDate from, LocalDate to) {
        LocalDate t = to != null ? to : LocalDate.now(clock);
        LocalDate f = from != null ? from : t.minusDays(29);
        if (f.isAfter(t) || f.plusDays(MAX_DAYS).isBefore(t)) {
            throw ApiException.badRequest("INVALID_RANGE", "기간은 1년 안에서 골라 주세요");
        }
        return new Range(f, t, Timestamp.from(f.atStartOfDay(clock.getZone()).toInstant()),
                Timestamp.from(t.plusDays(1).atStartOfDay(clock.getZone()).toInstant()));
    }

    @Transactional(readOnly = true)
    public HouseholdStats household(Long householdId, LocalDate from, LocalDate to) {
        Range r = range(from, to);
        Map<String, Object> lots = jdbc.sql("""
                SELECT
                  count(*) FILTER (WHERE created_at >= :start AND created_at < :end)                      AS added,
                  count(*) FILTER (WHERE status = 'USED_UP'   AND closed_at >= :start AND closed_at < :end) AS used_up,
                  count(*) FILTER (WHERE status = 'DISCARDED' AND closed_at >= :start AND closed_at < :end) AS discarded
                FROM pantry_lot WHERE household_id = :h
                """).param("h", householdId).param("start", r.start()).param("end", r.end()).query().singleRow();
        int usedUp = num(lots.get("used_up"));
        int discardedLots = num(lots.get("discarded"));

        List<Discarded> discarded = jdbc.sql("""
                SELECT i.canonical_name AS name, i.unit_type AS unit_type, -sum(e.qty_delta) AS qty, count(*) AS times
                FROM pantry_event e
                JOIN pantry_lot l ON l.id = e.lot_id
                JOIN ingredient i ON i.id = l.ingredient_id
                WHERE l.household_id = :h AND e.type = 'DISCARD' AND e.canceled_at IS NULL AND e.created_at >= :start AND e.created_at < :end
                GROUP BY i.canonical_name, i.unit_type
                ORDER BY times DESC, name
                """).param("h", householdId).param("start", r.start()).param("end", r.end())
                .query((rs, n) -> new Discarded(rs.getString("name"), Quantities.clean(rs.getBigDecimal("qty")),
                        baseUnit(rs.getString("unit_type")), rs.getInt("times")))
                .list();

        Map<String, Object> rc = jdbc.sql("""
                SELECT count(DISTINCT r.id)                                               AS confirmed,
                       count(rl.id) FILTER (WHERE NOT rl.user_added)                      AS ai_lines,
                       count(rl.id) FILTER (WHERE NOT rl.user_added AND rl.edited)        AS edited,
                       count(rl.id) FILTER (WHERE rl.user_added)                          AS user_added
                FROM receipt r LEFT JOIN receipt_line rl ON rl.receipt_id = r.id
                WHERE r.household_id = :h AND r.status = 'CONFIRMED'
                  AND r.confirmed_at >= :start AND r.confirmed_at < :end
                """).param("h", householdId).param("start", r.start()).param("end", r.end()).query().singleRow();
        int aiLines = num(rc.get("ai_lines"));
        int edited = num(rc.get("edited"));

        int cooks = jdbc.sql("SELECT count(*) FROM cook_log WHERE household_id = :h AND canceled_at IS NULL AND cooked_at >= :start AND cooked_at < :end")
                .param("h", householdId).param("start", r.start()).param("end", r.end()).query(Integer.class).single();
        List<RecipeCount> top = jdbc.sql("""
                SELECT rec.name AS name, count(*) AS times FROM cook_log c JOIN recipe rec ON rec.id = c.recipe_id
                WHERE c.household_id = :h AND c.canceled_at IS NULL AND c.cooked_at >= :start AND c.cooked_at < :end
                GROUP BY rec.name ORDER BY times DESC, name LIMIT 5
                """).param("h", householdId).param("start", r.start()).param("end", r.end())
                .query((rs, n) -> new RecipeCount(rs.getString("name"), rs.getInt("times"))).list();

        return new HouseholdStats(r.from(), r.to(),
                new Pantry(num(lots.get("added")), usedUp, discardedLots, ratio(discardedLots, usedUp + discardedLots), discarded),
                new Receipts(num(rc.get("confirmed")), aiLines, edited, ratio(edited, aiLines), num(rc.get("user_added"))),
                new Cooking(cooks, top));
    }

    /** 모델 비교용. 이 가구가 돌린 작업만 센다. */
    @Transactional(readOnly = true)
    public AiStats ai(Long householdId, LocalDate from, LocalDate to) {
        Range r = range(from, to);
        List<ModelStats> rows = jdbc.sql("""
                WITH j AS (
                    SELECT m.name AS model, j.type, j.status, j.output_valid, j.latency_ms
                    FROM ai_job j JOIN ai_model m ON m.id = j.model_id
                    WHERE j.household_id = :h AND j.created_at >= :start AND j.created_at < :end
                ), edits AS (
                    SELECT m.name AS model,
                           count(rl.id) FILTER (WHERE NOT rl.user_added)               AS ai_lines,
                           count(rl.id) FILTER (WHERE NOT rl.user_added AND rl.edited) AS edited
                    FROM receipt r JOIN ai_model m ON m.id = r.model_id
                    JOIN receipt_line rl ON rl.receipt_id = r.id
                    WHERE r.household_id = :h AND r.status = 'CONFIRMED'
                      AND r.confirmed_at >= :start AND r.confirmed_at < :end
                    GROUP BY m.name
                )
                SELECT j.model, j.type,
                       count(*)                                          AS jobs,
                       count(*) FILTER (WHERE j.status = 'DONE')         AS done,
                       count(*) FILTER (WHERE j.status = 'FAILED')       AS failed,
                       count(*) FILTER (WHERE j.output_valid = false)    AS invalid,
                       count(*) FILTER (WHERE j.output_valid IS NOT NULL) AS judged,
                       round(avg(j.latency_ms))::bigint                  AS avg_ms,  -- numeric은 Long으로 못 받는다
                       percentile_disc(0.5) WITHIN GROUP (ORDER BY j.latency_ms) AS p50,
                       percentile_disc(0.9) WITHIN GROUP (ORDER BY j.latency_ms) AS p90,
                       max(e.ai_lines) AS ai_lines, max(e.edited) AS edited
                FROM j LEFT JOIN edits e ON e.model = j.model AND j.type = 'RECEIPT_PARSE'
                GROUP BY j.model, j.type
                ORDER BY j.type, j.model
                """).param("h", householdId).param("start", r.start()).param("end", r.end())
                .query((rs, n) -> {
                    int judged = rs.getInt("judged");
                    int invalid = rs.getInt("invalid");
                    int aiLines = rs.getInt("ai_lines");
                    return new ModelStats(rs.getString("model"), rs.getString("type"), rs.getInt("jobs"),
                            rs.getInt("done"), rs.getInt("failed"), invalid, ratio(judged - invalid, judged),
                            rs.getObject("avg_ms", Long.class), rs.getObject("p50", Long.class),
                            rs.getObject("p90", Long.class), ratio(rs.getInt("edited"), aiLines));
                })
                .list();
        return new AiStats(r.from(), r.to(), rows);
    }

    private static int num(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    /** 분모가 0이면 null (0%가 아니라 "데이터 없음"). */
    static Double ratio(int part, int whole) {
        return whole == 0 ? null : Math.round(1000.0 * part / whole) / 1000.0;
    }

    private static String baseUnit(String unitType) {
        return switch (unitType) {
            case "WEIGHT" -> "g";
            case "VOLUME" -> "ml";
            default -> "개";
        };
    }
}
