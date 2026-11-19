package dev.seomyeongin.pantry.receipt;

import dev.seomyeongin.pantry.common.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 영수증 한 장. UPLOADED → PARSING → PARSED(사용자 확인 · 수정) → CONFIRMED(냉장고에 들어감).
 * 인식에 실패하면 FAILED, 다른 모델로 다시 인식할 수 있다.
 */
@Entity
@Table(name = "receipt")
public class Receipt {

    public enum Status { UPLOADED, PARSING, PARSED, CONFIRMED, FAILED }

    public enum Parser { VISION }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "household_id", nullable = false, updatable = false)
    private Long householdId;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    @Column(name = "image_path", nullable = false, updatable = false)
    private String imagePath;

    @Column(name = "store_name")
    private String storeName;

    @Column(name = "purchased_at")
    private LocalDate purchasedAt;

    @Column(name = "total_amount")
    private Integer totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    private Parser parser;

    @Column(name = "model_id")
    private Long modelId;

    @Column(name = "last_job_id")
    private Long lastJobId;

    @Column(name = "parse_ms")
    private Long parseMs;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @OneToMany(mappedBy = "receipt", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<ReceiptLine> lines = new ArrayList<>();

    protected Receipt() {}

    public Receipt(Long householdId, Long createdByUserId, String imagePath, Long modelId, Instant now) {
        this.householdId = householdId;
        this.createdByUserId = createdByUserId;
        this.imagePath = imagePath;
        this.modelId = modelId;
        this.status = Status.UPLOADED;
        this.createdAt = now;
    }

    void attachJob(Long jobId) {
        this.lastJobId = jobId;
    }

    void markParsing() {
        this.status = Status.PARSING;
    }

    /** 인식 결과로 품목을 통째로 바꾼다. 같은 작업이 다시 돌아도 한 벌만 남는다. */
    void clearLines() {
        lines.clear();
    }

    void applyParse(String storeName, LocalDate purchasedAt, Integer totalAmount, List<ReceiptLine> newLines,
                    long parseMs) {
        this.storeName = storeName;
        this.purchasedAt = purchasedAt;
        this.totalAmount = totalAmount;
        this.parser = Parser.VISION;
        this.parseMs = parseMs;
        newLines.forEach(this::addLine);
        this.status = Status.PARSED;
    }

    void markFailed() {
        this.status = Status.FAILED;
    }

    void addLine(ReceiptLine line) {
        line.attachTo(this);
        lines.add(line);
    }

    int nextLineNo() {
        return lines.stream().mapToInt(ReceiptLine::getLineNo).max().orElse(0) + 1;
    }

    /** 다른 모델로 다시 인식. 확정 전이고 인식이 끝난 상태에서만. */
    void resetForReparse(Long modelId) {
        if (status == Status.CONFIRMED) throw alreadyConfirmed();
        if (status != Status.PARSED && status != Status.FAILED) {
            throw ApiException.conflict("RECEIPT_BUSY", "아직 인식 중이에요");
        }
        lines.clear();
        this.modelId = modelId;
        this.parseMs = null;
        this.status = Status.UPLOADED;
    }

    void edit(LocalDate purchasedAt, String storeName) {
        requireEditable();
        if (purchasedAt != null) this.purchasedAt = purchasedAt;
        if (storeName != null) this.storeName = storeName.isBlank() ? null : storeName.trim();
    }

    void confirm(Instant now) {
        requireEditable();
        this.status = Status.CONFIRMED;
        this.confirmedAt = now;
    }

    /** 사용자가 고칠 수 있는 상태(인식 완료, 확정 전)인지. */
    void requireEditable() {
        if (status == Status.CONFIRMED) throw alreadyConfirmed();
        if (status != Status.PARSED) {
            throw ApiException.conflict("RECEIPT_NOT_READY", "인식이 끝난 뒤에 고칠 수 있어요");
        }
    }

    private static ApiException alreadyConfirmed() {
        return ApiException.conflict("RECEIPT_ALREADY_CONFIRMED", "이미 냉장고에 넣은 영수증이에요");
    }

    public Long getId() { return id; }
    public Long getHouseholdId() { return householdId; }
    public String getImagePath() { return imagePath; }
    public String getStoreName() { return storeName; }
    public LocalDate getPurchasedAt() { return purchasedAt; }
    public Integer getTotalAmount() { return totalAmount; }
    public Status getStatus() { return status; }
    public Long getModelId() { return modelId; }
    public Long getLastJobId() { return lastJobId; }
    public Long getParseMs() { return parseMs; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public List<ReceiptLine> getLines() { return lines; }
}
