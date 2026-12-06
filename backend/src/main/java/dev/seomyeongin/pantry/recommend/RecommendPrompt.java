package dev.seomyeongin.pantry.recommend;

import java.util.List;
import java.util.Map;

/** 냉장고 재료로 만들 요리 이름 제안. 레시피는 만들지 않는다 (고르면 "요리 이름으로 찾기"로). */
final class RecommendPrompt {
    private RecommendPrompt() {}

    static final String VERSION = "recommend-v2";

    static final String SYSTEM = """
            너는 한국 가정식 요리사다. 냉장고에 있는 재료로 집에서 만들 수 있는 요리를 고른다.
            반드시 주어진 JSON 형식으로만 답한다.""";

    /** allergy: 같이 사는 사람의 알레르기 재료 이름 (없으면 빈 문자열) */
    static String user(String pantryLines, String exclude, String allergy) {
        String allergyLine = allergy.isEmpty() ? ""
                : "\n- 알레르기 재료: " + allergy + ". 이 재료가 조금이라도 들어가는 요리는 제안하지 말 것.";
        return """
                냉장고 재료 (D-숫자는 유통기한까지 남은 날):
                %s

                이 재료로 두 사람이 저녁으로 먹을 요리 3가지를 골라 줘.
                - 유통기한이 3일 이하로 남은 재료를 쓰는 요리를 먼저.
                - 냉장고에 없는 재료는 요리마다 2개 이하 (소금 · 간장 같은 기본 양념은 빼고 센다).
                - 이미 아는 요리는 빼기: %s
                - name: 요리 이름. reason: 고른 이유 한 문장. uses: 이 요리에 쓰는 냉장고 재료 이름.%s""".formatted(pantryLines, exclude, allergyLine);
    }

    static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of("dishes", Map.of(
                    "type", "array",
                    "items", Map.of(
                            "type", "object",
                            "properties", Map.of(
                                    "name", Map.of("type", "string"),
                                    "reason", Map.of("type", "string"),
                                    "uses", Map.of("type", "array", "items", Map.of("type", "string"))),
                            "required", List.of("name", "reason", "uses")))),
            "required", List.of("dishes"));

    record Parsed(List<Dish> dishes) {}

    record Dish(String name, String reason, List<String> uses) {}
}
