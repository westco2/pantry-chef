package dev.seomyeongin.pantry.job;

import dev.seomyeongin.pantry.ai.AiProperties;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * DB 테이블을 작업 큐로 쓴다. 워커가 여러 개여도 같은 작업을 두 번 가져가지 않도록
 * {@code FOR UPDATE SKIP LOCKED}로 다른 워커가 잡고 있는 줄은 건너뛴다.
 */
@Service
public class AiJobQueue {

    private final AiJobRepository jobs;
    private final JdbcClient jdbc;
    private final AiProperties props;
    private final Clock clock;

    public AiJobQueue(AiJobRepository jobs, JdbcClient jdbc, AiProperties props, Clock clock) {
        this.jobs = jobs;
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    /** 호출한 쪽의 트랜잭션에 함께 들어간다 (영수증 저장과 작업 등록이 같이 커밋되도록). */
    @Transactional(propagation = Propagation.MANDATORY)
    public AiJob enqueue(Long householdId, Long userId, AiJob.Type type, Long modelId, String promptVersion,
                         String payloadJson) {
        return jobs.save(new AiJob(householdId, userId, type, modelId, promptVersion, payloadJson, clock.instant()));
    }

    /**
     * 가장 오래 기다린 작업 하나를 RUNNING으로 바꾸고 id를 돌려준다. 고르기와 바꾸기가 한 문장이라
     * 그 사이에 다른 워커가 끼어들 수 없다. 모델 호출은 이 트랜잭션이 끝난 뒤에 한다 (DB 연결을 오래 잡지 않게).
     */
    @Transactional
    public Optional<Long> claimNext() {
        return jdbc.sql("""
                        UPDATE ai_job SET status = 'RUNNING', attempts = attempts + 1, started_at = :now
                        WHERE id = (SELECT id FROM ai_job
                                    WHERE status = 'QUEUED'
                                    ORDER BY priority, created_at, id
                                    LIMIT 1
                                    FOR UPDATE SKIP LOCKED)
                        RETURNING id
                        """)
                .param("now", Timestamp.from(clock.instant()))
                .query(Long.class)
                .optional();
    }

    /**
     * @param ahead           이 작업보다 먼저 처리될 작업 수 (처리 중인 것 포함). 처리 중이거나 끝났으면 0
     * @param estimatedWaitMs 시작까지 예상 시간
     * @param estimatedRunMs  이 작업 자체의 예상 처리 시간
     */
    public record Position(int ahead, long estimatedWaitMs, long estimatedRunMs) {}

    /** 기록이 없을 때 쓰는 작업 한 건의 예상 시간. */
    static final long DEFAULT_ESTIMATE_MS = 30_000;
    private static final int RECENT_FOR_ESTIMATE = 20;

    /**
     * 큐에서의 위치와 예상 시간. 예상은 모델 · 작업 종류별 최근 처리 시간의 중앙값.
     * 다른 가구의 작업도 같은 큐를 쓰므로 개수만 센다 (내용은 보이지 않는다).
     */
    @Transactional(readOnly = true)
    public Position position(AiJob job) {
        Map<String, Long> estimates = new HashMap<>();
        jdbc.sql("""
                        SELECT model_id, type, percentile_disc(0.5) WITHIN GROUP (ORDER BY latency_ms) AS p50
                        FROM (SELECT model_id, type, latency_ms,
                                     row_number() OVER (PARTITION BY model_id, type ORDER BY finished_at DESC) AS rn
                              FROM ai_job WHERE status = 'DONE' AND latency_ms IS NOT NULL) recent
                        WHERE rn <= :recent
                        GROUP BY model_id, type
                        """)
                .param("recent", RECENT_FOR_ESTIMATE)
                .query(rs -> { estimates.put(rs.getLong("model_id") + ":" + rs.getString("type"), rs.getLong("p50")); });
        long own = estimates.getOrDefault(job.getModelId() + ":" + job.getType(), DEFAULT_ESTIMATE_MS);
        if (job.getStatus() != AiJob.Status.QUEUED) return new Position(0, 0, own);

        long[] wait = {0};
        int[] ahead = {0};
        long now = clock.millis();
        jdbc.sql("""
                        SELECT model_id, type, status, started_at FROM ai_job
                        WHERE status = 'RUNNING'
                           OR (status = 'QUEUED' AND (priority, created_at, id) < (:priority, :createdAt, :id))
                        """)
                .param("priority", job.getPriority())
                .param("createdAt", Timestamp.from(job.getCreatedAt()))
                .param("id", job.getId())
                .query(rs -> {
                    ahead[0]++;
                    long est = estimates.getOrDefault(rs.getLong("model_id") + ":" + rs.getString("type"),
                            DEFAULT_ESTIMATE_MS);
                    Timestamp started = rs.getTimestamp("started_at");
                    wait[0] += "RUNNING".equals(rs.getString("status")) && started != null
                            ? Math.max(0, est - (now - started.getTime())) : est;
                });
        return new Position(ahead[0], wait[0], own);
    }

    /**
     * 같은 요청이 이미 큐에 있거나 처리 중이면 그 작업 id. 호출한 쪽 트랜잭션에서
     * {@link #lockKey}로 먼저 잠가야 "확인 후 등록" 사이에 다른 요청이 끼어들지 않는다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> findInFlight(AiJob.Type type, String payloadField, String value) {
        return jdbc.sql("""
                        SELECT id FROM ai_job
                        WHERE type = :type AND status IN ('QUEUED', 'RUNNING') AND payload ->> :field = :value
                        ORDER BY id LIMIT 1
                        """)
                .param("type", type.name()).param("field", payloadField).param("value", value)
                .query(Long.class)
                .optional();
    }

    /** 트랜잭션이 끝날 때까지 같은 키를 가진 다른 요청을 기다리게 한다 (PostgreSQL advisory lock). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockKey(String key) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtext(:key))::text").param("key", key).query(String.class).single();
    }

    @Transactional(readOnly = true)
    public AiJob get(Long id) {
        return jobs.findById(id).orElseThrow();
    }

    @Transactional
    public void complete(Long id, String resultJson, long latencyMs) {
        jobs.findById(id).orElseThrow().complete(resultJson, latencyMs, clock.instant());
    }

    /** @return 다시 큐에 넣었으면 true, 최종 실패면 false */
    @Transactional
    public boolean failOrRetry(Long id, String error, Boolean outputValid, boolean retryable) {
        return jobs.findById(id).orElseThrow()
                .failOrRetry(error, outputValid, retryable, props.maxAttempts(), clock.instant());
    }

    /** 서버가 작업 도중 꺼졌다면 RUNNING으로 남은 작업을 다시 큐에 넣는다. 워커가 한 대뿐일 때만 안전하다. */
    @Transactional
    public int requeueInterrupted() {
        return jdbc.sql("UPDATE ai_job SET status = 'QUEUED', started_at = NULL WHERE status = 'RUNNING'").update();
    }
}
