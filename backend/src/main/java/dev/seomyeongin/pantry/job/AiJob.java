package dev.seomyeongin.pantry.job;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 오래 걸리는 AI 작업 한 건. 서버 메모리가 아니라 DB에 두어 재시작해도 사라지지 않는다.
 * 상태 변경(가져가기 · 완료 · 실패)은 {@link AiJobQueue}만 한다.
 */
@Entity
@Table(name = "ai_job")
public class AiJob {

    /**
     * 작업 종류와 우선순위(작을수록 먼저). 사람이 화면에서 기다리는 작업이 먼저,
     * 모델 비교처럼 몇 분씩 걸리는 뒷작업은 나중.
     */
    public enum Type {
        RECEIPT_PARSE(0), RECIPE_LOOKUP(0), RECOMMEND(1), RECEIPT_COMPARE(9);

        private final short priority;

        Type(int priority) {
            this.priority = (short) priority;
        }

        public short priority() {
            return priority;
        }
    }

    public enum Status { QUEUED, RUNNING, DONE, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false, updatable = false)
    private short priority;

    @Column(name = "model_id", nullable = false, updatable = false)
    private Long modelId;

    @Column(name = "prompt_version", nullable = false, updatable = false)
    private String promptVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private String payload;

    @JdbcTypeCode(SqlTypes.JSON)
    private String result;

    private String error;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "output_valid")
    private Boolean outputValid;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected AiJob() {}

    public AiJob(Long householdId, Long userId, Type type, Long modelId, String promptVersion, String payload,
                 Instant now) {
        this.householdId = householdId;
        this.userId = userId;
        this.type = type;
        this.priority = type.priority();
        this.status = Status.QUEUED;
        this.modelId = modelId;
        this.promptVersion = promptVersion;
        this.payload = payload;
        this.createdAt = now;
    }

    void complete(String result, long latencyMs, Instant now) {
        this.status = Status.DONE;
        this.result = result;
        this.latencyMs = latencyMs;
        this.outputValid = true;
        this.error = null;
        this.finishedAt = now;
    }

    /** 다시 시도할 수 있으면 QUEUED로 돌리고 true. 아니면 FAILED. */
    boolean failOrRetry(String error, Boolean outputValid, boolean retryable, int maxAttempts, Instant now) {
        this.error = error.length() > 500 ? error.substring(0, 500) : error;
        this.outputValid = outputValid;
        if (retryable && attempts < maxAttempts) {
            this.status = Status.QUEUED;
            this.startedAt = null;
            return true;
        }
        this.status = Status.FAILED;
        this.finishedAt = now;
        return false;
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public Long getUserId() { return userId; }
    public Type getType() { return type; }
    public short getPriority() { return priority; }
    public Status getStatus() { return status; }
    public Long getModelId() { return modelId; }
    public String getPromptVersion() { return promptVersion; }
    public String getPayload() { return payload; }
    public String getResult() { return result; }
    public String getError() { return error; }
    public int getAttempts() { return attempts; }
    public Long getLatencyMs() { return latencyMs; }
    public Boolean getOutputValid() { return outputValid; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
