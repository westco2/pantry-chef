package dev.seomyeongin.pantry.ai;

import dev.seomyeongin.pantry.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작업에 쓸 모델을 정한다. 순서: 요청에서 고른 모델 → 가구의 작업별 설정 → 시스템 기본값.
 * 고른 모델을 쓸 수 없으면 다른 모델로 몰래 바꾸지 않고 실패시킨다 (모델별 비교 기록이 섞이지 않게).
 */
@Service
public class ModelResolver {

    private final AiModelRepository models;
    private final HouseholdAiSettingRepository settings;
    private final AiProperties props;

    public ModelResolver(AiModelRepository models, HouseholdAiSettingRepository settings, AiProperties props) {
        this.models = models;
        this.settings = settings;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public AiModel resolve(Long householdId, AiTask task, Long requestedModelId) {
        if (requestedModelId != null) {
            AiModel model = models.findById(requestedModelId)
                    .orElseThrow(() -> ApiException.badRequest("MODEL_NOT_FOUND", "없는 모델이에요"));
            return requireUsable(model, task);
        }
        var setting = settings.findById(new HouseholdAiSetting.Key(householdId, task));
        if (setting.isPresent()) {
            return requireUsable(models.findById(setting.get().getModelId()).orElseThrow(), task);
        }
        AiModel fallback = models.findByName(props.defaultModel())
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                        "기본 AI 모델(" + props.defaultModel() + ")이 설치되어 있지 않아요"));
        return requireUsable(fallback, task);
    }

    /** 모델이 이 작업에 쓸 수 있는지. 설정을 저장할 때도 쓴다. */
    static AiModel requireUsable(AiModel model, AiTask task) {
        if (!model.isEnabled()) {
            throw ApiException.badRequest("MODEL_UNAVAILABLE", "지금 쓸 수 없는 모델이에요: " + model.getName());
        }
        if (task.needsVision() && !model.isSupportsVision()) {
            throw ApiException.badRequest("MODEL_NO_VISION", "이미지를 읽지 못하는 모델이에요: " + model.getName());
        }
        return model;
    }
}
