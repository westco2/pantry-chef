package dev.seomyeongin.pantry.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** 가구의 작업별 기본 모델. 없으면 시스템 기본 모델을 쓴다. */
@Entity
@Table(name = "household_ai_setting")
@IdClass(HouseholdAiSetting.Key.class)
public class HouseholdAiSetting {

    public record Key(Long householdId, AiTask task) implements Serializable {
        public Key() { this(null, null); }
    }

    @Id
    @Column(name = "household_id")
    private Long householdId;

    @Id
    @Enumerated(EnumType.STRING)
    private AiTask task;

    @Column(name = "model_id", nullable = false)
    private Long modelId;

    protected HouseholdAiSetting() {}

    public HouseholdAiSetting(Long householdId, AiTask task, Long modelId) {
        this.householdId = householdId;
        this.task = task;
        this.modelId = modelId;
    }

    void changeModel(Long modelId) {
        this.modelId = modelId;
    }

    public AiTask getTask() { return task; }
    public Long getModelId() { return modelId; }
}
