package dev.seomyeongin.pantry.support;

import dev.seomyeongin.pantry.ai.LlmClient;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 테스트용 모델. 정해 둔 응답을 차례로 돌려주고, 정해 둔 것이 없으면 기본 영수증을 돌려준다.
 * 실제 모델의 정확도는 테스트하지 않는다. 테스트하는 것은 그 출력을 받아 처리하는 코드다.
 */
public class FakeLlmClient implements LlmClient {

    public static final String VISION_A = "gemma4:26b";      // 시스템 기본값과 같은 이름
    public static final String VISION_B = "qwen3.8:27b";
    public static final String TEXT_ONLY = "text-only:8b";
    public static final String RETIRED = "retired-vision:4b"; // 설치 목록에서 빼는 테스트용
    public static final long PROCESS_MS = 1234;

    private final Deque<Object> script = new ConcurrentLinkedDeque<>();
    private final List<LlmRequest> calls = Collections.synchronizedList(new ArrayList<>());
    private final List<String> warmedUp = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean retiredInstalled = true;

    public void willReturn(String content) {
        script.add(content);
    }

    public void willThrow(RuntimeException e) {
        script.add(e);
    }

    public void setRetiredInstalled(boolean installed) {
        this.retiredInstalled = installed;
    }

    public void reset() {
        script.clear();
        calls.clear();
    }

    public List<String> warmedUp() {
        return List.copyOf(warmedUp);
    }

    @Override
    public long warmUp(String model) {
        warmedUp.add(model);
        return 0;
    }

    public List<LlmRequest> calls() {
        return List.copyOf(calls);
    }

    @Override
    public List<ModelInfo> listModels() {
        List<ModelInfo> list = new ArrayList<>(List.of(
                new ModelInfo(VISION_A, true), new ModelInfo(VISION_B, true), new ModelInfo(TEXT_ONLY, false)));
        if (retiredInstalled) list.add(new ModelInfo(RETIRED, true));
        return list;
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        calls.add(request);
        Object next = script.poll();
        if (next instanceof RuntimeException e) throw e;
        String content = next != null ? (String) next : defaultFor(request);
        return new LlmResponse(content, 0, PROCESS_MS);
    }

    /** 요청한 출력 형식(스키마)을 보고 기본 응답을 고른다. */
    @SuppressWarnings("unchecked")
    private static String defaultFor(LlmRequest request) {
        var props = (java.util.Map<String, Object>) request.jsonSchema().get("properties");
        if (props.containsKey("dishes")) return defaultRecommend();
        return request.images().isEmpty() ? defaultRecipe() : defaultReceipt();
    }

    public static String defaultRecommend() {
        return """
                {"dishes":[
                 {"name":"대파계란볶음밥","reason":"곧 시드는 대파를 쓸 수 있어요","uses":["대파","계란","쌀"]},
                 {"name":" ","reason":"이름이 빈 제안은 버려진다","uses":[]},
                 {"name":"계란말이","reason":"계란이 많아요","uses":["계란","대파"]}
                ]}""";
    }

    /**
     * 김치찌개 2인분. 사전에 바로 연결되는 재료, 사전에 없는 재료(고춧가루, 소금), 계량 단위(큰술, 모),
     * 없어도 되는 재료(양파), 넣지 않아야 할 물이 섞여 있다.
     */
    public static String defaultRecipe() {
        return """
                {"isDish":true,"name":"김치찌개","servings":2,"cookTimeMin":30,"difficulty":"쉬움","ingredients":[
                 {"name":"김치","qty":300,"unit":"g","optional":false},
                 {"name":"돼지고기","qty":200,"unit":"g","optional":false},
                 {"name":"두부","qty":1,"unit":"모","optional":false},
                 {"name":"대파","qty":0.5,"unit":"개","optional":false},
                 {"name":"고춧가루","qty":1,"unit":"큰술","optional":false},
                 {"name":"간장","qty":1,"unit":"큰술","optional":false},
                 {"name":"양파","qty":0.5,"unit":"개","optional":true},
                 {"name":"소금","qty":null,"unit":"약간","optional":false},
                 {"name":"물","qty":500,"unit":"ml","optional":false}
                ],"steps":["김치와 돼지고기를 볶는다","물을 붓고 끓인다","두부와 대파를 넣고 한소끔 더 끓인다"]}""";
    }

    /** 어제 산 영수증. 사전에 바로 연결되는 것(대파, 우유, 달걀→계란)과 안 되는 것(삼겹살, 깐마늘)이 섞여 있다. */
    public static String defaultReceipt() {
        String yesterday = LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1).toString();
        return """
                {"storeName":"동네마트","purchasedAt":"%s","totalAmount":37430,"items":[
                 {"rawName":"국산 대파 1단","qty":1,"price":2980,"isIngredient":true,"ingredientName":"대파","amountPerItem":null,"unit":null},
                 {"rawName":"한돈 삼겹살 구이용 600g","qty":1,"price":15900,"isIngredient":true,"ingredientName":"삼겹살","amountPerItem":600,"unit":"g"},
                 {"rawName":"서울우유 1L","qty":2,"price":5960,"isIngredient":true,"ingredientName":"우유","amountPerItem":1,"unit":"l"},
                 {"rawName":"국산 깐마늘 200g","qty":1,"price":3500,"isIngredient":true,"ingredientName":"깐마늘","amountPerItem":200,"unit":"g"},
                 {"rawName":"비닐봉투 20L","qty":1,"price":100,"isIngredient":false,"ingredientName":null,"amountPerItem":null,"unit":null},
                 {"rawName":"무항생제 계란 30구","qty":1,"price":8990,"isIngredient":true,"ingredientName":"달걀","amountPerItem":30,"unit":"개"}
                ]}""".formatted(yesterday);
    }
}
