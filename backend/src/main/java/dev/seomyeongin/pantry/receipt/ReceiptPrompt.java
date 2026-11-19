package dev.seomyeongin.pantry.receipt;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 영수증 인식 프롬프트와 출력 형식. 문구를 바꾸면 VERSION을 올린다 (작업 기록에 남아 버전별로 비교할 수 있다).
 * 모델에게는 "읽기"와 "일반 재료 이름 붙이기"까지만 맡긴다. 재료 사전과 연결하는 일은 코드가 한다.
 */
final class ReceiptPrompt {
    private ReceiptPrompt() {}

    static final String VERSION = "receipt-v1";

    static final String SYSTEM = """
            너는 한국 마트 영수증 사진을 읽는 도우미다. 사진에 보이는 것만 적고, 보이지 않는 것은 지어내지 않는다.
            반드시 주어진 JSON 형식으로만 답한다.""";

    static final String USER = """
            이 영수증의 상품 줄을 하나씩 읽어 줘.

            - 할인, 쿠폰, 합계, 부가세, 포인트, 결제 수단 줄은 items에 넣지 않는다.
            - rawName: 영수증에 적힌 상품명 그대로.
            - qty: 구매 개수(수량 열). 안 보이면 1.
            - price: 그 줄의 금액(원, 정수). 안 보이면 null.
            - isIngredient: 요리 재료(채소, 과일, 고기, 생선, 달걀, 우유 · 치즈, 두부, 쌀 · 면, 양념, 김치 · 햄 같은 가공식품)면 true.
              생활용품, 봉투, 음료수, 과자, 술은 false.
            - ingredientName: 재료라면 브랜드 · 원산지 · 용량을 뺀 일반 재료 이름. 재료가 아니면 null.
              예: "국산 깐마늘 200g" → "깐마늘", "서울우유 1L" → "우유", "한돈 삼겹살 구이용" → "삼겹살".
            - amountPerItem, unit: 상품명에 용량이 있으면 1개당 양과 단위(g, kg, ml, l, 개 중 하나).
              예: "깐마늘 200g" → 200, "g". "계란 30구" → 30, "개". 용량이 없으면 둘 다 null.
            - storeName: 가게 이름. purchasedAt: 구매 날짜(YYYY-MM-DD). totalAmount: 합계 금액(원).
              안 보이면 null.""";

    static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "storeName", nullable("string"),
                    "purchasedAt", nullable("string"),
                    "totalAmount", nullable("integer"),
                    "items", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "rawName", Map.of("type", "string"),
                                            "qty", Map.of("type", "number"),
                                            "price", nullable("integer"),
                                            "isIngredient", Map.of("type", "boolean"),
                                            "ingredientName", nullable("string"),
                                            "amountPerItem", nullable("number"),
                                            "unit", nullable("string")),
                                    "required", List.of("rawName", "qty", "price", "isIngredient",
                                            "ingredientName", "amountPerItem", "unit")))),
            "required", List.of("storeName", "purchasedAt", "totalAmount", "items"));

    private static Map<String, Object> nullable(String type) {
        return Map.of("type", List.of(type, "null"));
    }

    /** 모델 출력(JSON) → Parsed. 형식이 틀리면 InvalidOutputException (다시 시도 가능). */
    static Parsed parse(tools.jackson.databind.ObjectMapper json, String content) {
        try {
            Parsed parsed = json.readValue(content, Parsed.class);
            if (parsed == null || parsed.items() == null) {
                throw new dev.seomyeongin.pantry.job.AiJobHandler.InvalidOutputException("items가 없음", null);
            }
            return parsed;
        } catch (tools.jackson.core.JacksonException e) {
            throw new dev.seomyeongin.pantry.job.AiJobHandler.InvalidOutputException(e.getOriginalMessage(), e);
        }
    }

    /** 모델 출력. 형식만 맞았을 뿐 값은 믿지 않고 {@link ReceiptSuggester}에서 다시 확인한다. */
    record Parsed(String storeName, String purchasedAt, Integer totalAmount, List<Item> items) {}

    record Item(String rawName, BigDecimal qty, Integer price, Boolean isIngredient, String ingredientName,
                BigDecimal amountPerItem, String unit) {}
}
