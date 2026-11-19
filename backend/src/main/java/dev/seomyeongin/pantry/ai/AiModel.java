package dev.seomyeongin.pantry.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Ollama에 설치된 모델. 서버 시작 때 Ollama 목록과 맞춘다. 사라진 모델은 지우지 않고 enabled=false. */
@Entity
@Table(name = "ai_model")
public class AiModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "supports_vision", nullable = false)
    private boolean supportsVision;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AiModel() {}

    public AiModel(String name, String displayName, boolean supportsVision, Instant createdAt) {
        this.name = name;
        this.displayName = displayName;
        this.supportsVision = supportsVision;
        this.enabled = true;
        this.createdAt = createdAt;
    }

    void syncWith(boolean supportsVision, boolean enabled) {
        this.supportsVision = supportsVision;
        this.enabled = enabled;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getDisplayName() { return displayName; }
    public boolean isSupportsVision() { return supportsVision; }
    public boolean isEnabled() { return enabled; }
}
