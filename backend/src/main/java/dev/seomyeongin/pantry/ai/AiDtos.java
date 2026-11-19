package dev.seomyeongin.pantry.ai;

import java.util.Map;

public final class AiDtos {
    private AiDtos() {}

    public record ModelResponse(Long id, String name, String displayName, boolean supportsVision,
                                boolean enabled, boolean isDefault) {
        static ModelResponse of(AiModel m, String defaultName) {
            return new ModelResponse(m.getId(), m.getName(), m.getDisplayName(), m.isSupportsVision(),
                    m.isEnabled(), m.getName().equals(defaultName));
        }
    }

    /** 작업별 모델. 설정이 없으면 null(시스템 기본값을 씀). */
    public record AiSettingsResponse(Map<AiTask, ModelResponse> models) {}
}
