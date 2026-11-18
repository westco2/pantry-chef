package dev.seomyeongin.pantry.ingredient;

/** 재료가 어떤 단위로 세어지는지. 냉장고 수량은 baseUnit으로만 저장한다. */
public enum UnitType {
    WEIGHT,
    VOLUME,
    COUNT;

    /**
     * Unit과 서로 참조하므로 필드에 담지 않고 매번 고른다.
     * (생성자에서 Unit.G를 읽으면 Unit 초기화가 끝나기 전이라 null이 들어간다.)
     */
    public Unit baseUnit() {
        return switch (this) {
            case WEIGHT -> Unit.G;
            case VOLUME -> Unit.ML;
            case COUNT -> Unit.EA;
        };
    }
}
