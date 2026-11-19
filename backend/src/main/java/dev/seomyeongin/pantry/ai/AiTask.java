package dev.seomyeongin.pantry.ai;

/** 가구가 작업마다 다른 모델을 고를 수 있는 단위. */
public enum AiTask {
    /** 영수증 사진 → 품목 · 수량 · 재료 분류. 이미지 입력이 되는 모델만. */
    RECEIPT_PARSE(true),
    /** 레시피 만들기 (Phase 3). */
    RECIPE_GEN(false);

    private final boolean needsVision;

    AiTask(boolean needsVision) {
        this.needsVision = needsVision;
    }

    public boolean needsVision() {
        return needsVision;
    }
}
