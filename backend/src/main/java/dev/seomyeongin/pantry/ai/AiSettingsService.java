package dev.seomyeongin.pantry.ai;

import dev.seomyeongin.pantry.ai.AiDtos.AiSettingsResponse;
import dev.seomyeongin.pantry.ai.AiDtos.ModelResponse;
import dev.seomyeongin.pantry.common.ApiException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiSettingsService {

    private final AiModelRepository models;
    private final HouseholdAiSettingRepository settings;
    private final AiProperties props;

    public AiSettingsService(AiModelRepository models, HouseholdAiSettingRepository settings, AiProperties props) {
        this.models = models;
        this.settings = settings;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<ModelResponse> listModels() {
        return models.findAllByOrderByName().stream().map(m -> ModelResponse.of(m, props.defaultModel())).toList();
    }

    @Transactional(readOnly = true)
    public AiSettingsResponse get(Long householdId) {
        Map<AiTask, ModelResponse> result = new EnumMap<>(AiTask.class);
        for (AiTask task : AiTask.values()) result.put(task, null);
        for (HouseholdAiSetting s : settings.findByHouseholdId(householdId)) {
            models.findById(s.getModelId()).ifPresent(m -> result.put(s.getTask(), ModelResponse.of(m, props.defaultModel())));
        }
        return new AiSettingsResponse(result);
    }

    /** 값이 null인 작업은 설정을 지워 기본값으로 돌린다. 요청에 없는 작업은 그대로 둔다. */
    @Transactional
    public AiSettingsResponse update(Long householdId, Map<AiTask, Long> changes) {
        changes.forEach((task, modelId) -> {
            var key = new HouseholdAiSetting.Key(householdId, task);
            if (modelId == null) {
                settings.deleteById(key);
                return;
            }
            AiModel model = models.findById(modelId)
                    .orElseThrow(() -> ApiException.badRequest("MODEL_NOT_FOUND", "없는 모델이에요"));
            ModelResolver.requireUsable(model, task);
            settings.findById(key).ifPresentOrElse(s -> s.changeModel(modelId),
                    () -> settings.save(new HouseholdAiSetting(householdId, task, modelId)));
        });
        return get(householdId);
    }
}
