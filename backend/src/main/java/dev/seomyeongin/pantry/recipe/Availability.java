package dev.seomyeongin.pantry.recipe;

/** 레시피 재료 한 줄이 이 가구의 냉장고에 있는지. */
public enum Availability {
    /** 충분히 있음 (양을 비교할 수 없으면 조금이라도 있음) */
    HAVE,
    /** 있지만 모자람 */
    SHORT,
    /** 없음 */
    MISSING,
    /** 재료 사전에 연결되지 않아 판단할 수 없음 */
    UNKNOWN
}
