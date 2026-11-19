package dev.seomyeongin.pantry.recipe;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 요리 이름 → 레시피 프롬프트. 문구를 바꾸면 VERSION을 올린다.
 * 모델은 레시피만 쓴다. 재료 사전 연결과 "있는지 / 사야 하는지" 판단은 코드가 한다.
 */
final class RecipePrompt {
    private RecipePrompt() {}

    static final String VERSION = "recipe-v1";
    static final int DEFAULT_SERVINGS = 2;

    static final String SYSTEM = """
            너는 한국 가정식 요리사다. 집에서 두 사람이 먹을 현실적인 레시피를 쓴다.
            반드시 주어진 JSON 형식으로만 답한다.""";

    static String user(String dishName) {
        return """
                요리: %s

                - isDish: 위 요리가 먹는 요리 이름이면 true. 요리가 아니면 false로 하고 나머지는 빈 값으로 둔다.
                - name: 요리의 일반적인 이름.
                - servings: 2. cookTimeMin: 걸리는 시간(분). difficulty: 쉬움, 보통, 어려움 중 하나.
                - ingredients: 들어가는 재료. 물과 얼음은 넣지 않는다.
                  - name: 브랜드 · 부위 설명을 뺀 일반 재료 이름 (예: "돼지고기 앞다리살" → "돼지고기", "다진 마늘" → "마늘").
                  - qty, unit: 2인분 양. unit은 g, kg, ml, l, 개, 큰술, 작은술, 컵, 약간 중 하나.
                    소금 · 후추처럼 조금 넣는 것은 qty null, unit "약간".
                  - optional: 없어도 만들 수 있는 재료면 true.
                - steps: 만드는 순서. 한 단계에 한 문장, 8단계 이하.""".formatted(dishName);
    }

    static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "isDish", Map.of("type", "boolean"),
                    "name", Map.of("type", "string"),
                    "servings", Map.of("type", "integer"),
                    "cookTimeMin", Map.of("type", List.of("integer", "null")),
                    "difficulty", Map.of("type", List.of("string", "null")),
                    "ingredients", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "name", Map.of("type", "string"),
                                            "qty", Map.of("type", List.of("number", "null")),
                                            "unit", Map.of("type", List.of("string", "null")),
                                            "optional", Map.of("type", "boolean")),
                                    "required", List.of("name", "qty", "unit", "optional"))),
                    "steps", Map.of("type", "array", "items", Map.of("type", "string"))),
            "required", List.of("isDish", "name", "servings", "cookTimeMin", "difficulty", "ingredients", "steps"));

    record Parsed(Boolean isDish, String name, Integer servings, Integer cookTimeMin, String difficulty,
                  List<Item> ingredients, List<String> steps) {}

    record Item(String name, BigDecimal qty, String unit, Boolean optional) {}
}
