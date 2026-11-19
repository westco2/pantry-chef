package dev.seomyeongin.pantry.ai;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Ollama HTTP API. 구조화 출력(format에 JSON Schema)을 쓰고, 생각 과정(think)은 끈다.
 * 같은 입력이면 같은 답이 나오도록 temperature 0.
 */
@Component
public class OllamaClient implements LlmClient {

    /** Ollama 기본값. 모델 비교에만 쓰는 모델은 이만큼만 남겨 둔다. */
    static final String SHORT_KEEP_ALIVE = "5m";

    private final RestClient http;
    private final String keepAlive;
    private final String defaultModel;
    private final int numCtx;

    public OllamaClient(AiProperties props) {
        this.numCtx = props.numCtx();
        this.keepAlive = props.keepAliveParam();
        this.defaultModel = props.defaultModel();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(props.timeout());
        this.http = RestClient.builder().baseUrl(props.ollamaUrl()).requestFactory(factory).build();
    }

    /**
     * 이름은 /api/tags에서, 기능은 모델마다 /api/show에서 가져온다.
     * /api/tags의 capabilities는 모델에 따라 빠져 있다 (gemma4:26b는 이미지를 읽는데 vision이 없음).
     */
    @Override
    public List<ModelInfo> listModels() {
        TagsResponse tags = call(() -> http.get().uri("/api/tags").retrieve().body(TagsResponse.class));
        List<ModelInfo> result = new ArrayList<>();
        if (tags != null && tags.models() != null) {
            for (Tag t : tags.models()) {
                ShowResponse show = call(() -> http.post().uri("/api/show").body(Map.of("model", t.name()))
                        .retrieve().body(ShowResponse.class));
                List<String> caps = show != null && show.capabilities() != null ? show.capabilities() : List.of();
                result.add(new ModelInfo(t.name(), caps.contains("vision")));
            }
        }
        return result;
    }

    @Override
    public LlmResponse chat(LlmRequest req) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("role", "user");
        user.put("content", req.prompt());
        if (!req.images().isEmpty()) {
            user.put("images", req.images().stream().map(b -> Base64.getEncoder().encodeToString(b)).toList());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", req.model());
        body.put("messages", List.of(Map.of("role", "system", "content", req.system()), user));
        body.put("stream", false);
        body.put("think", false);
        body.put("format", req.jsonSchema());
        body.put("options", options(Map.of("temperature", 0)));
        body.put("keep_alive", keepAliveFor(req.model()));

        ChatResponse res = call(() -> http.post().uri("/api/chat").body(body).retrieve().body(ChatResponse.class));
        if (res == null || res.message() == null || res.message().content() == null) {
            throw new LlmException("Ollama 응답이 비어 있음", true, null);
        }
        long loadMs = nanosToMs(res.load_duration());
        long totalMs = nanosToMs(res.total_duration());
        return new LlmResponse(res.message().content(), loadMs, Math.max(0, totalMs - loadMs));
    }

    /**
     * 오래 남겨 두는 건 기본 모델만. 처음에는 모든 모델에 30분을 줬는데, 모델 비교로 gemma4:31b를 부르자
     * Ollama가 기본 모델을 내리고 31b(22GB)를 30분 동안 붙잡고 있었다.
     */
    String keepAliveFor(String model) {
        return model.equals(defaultModel) ? keepAlive : SHORT_KEEP_ALIVE;
    }

    /** 프롬프트 없이 /api/generate를 부르면 Ollama는 모델만 올리고 끝낸다. */
    @Override
    public long warmUp(String model) {
        long start = System.nanoTime();
        // 미리 올릴 때도 같은 num_ctx를 줘야 한다. 다르면 첫 요청에서 Ollama가 모델을 다시 올린다.
        call(() -> http.post().uri("/api/generate").body(Map.of("model", model, "keep_alive", keepAliveFor(model),
                        "options", options(Map.of())))
                .retrieve().toBodilessEntity());
        return (System.nanoTime() - start) / 1_000_000;
    }

    private Map<String, Object> options(Map<String, Object> base) {
        Map<String, Object> o = new LinkedHashMap<>(base);
        if (numCtx > 0) o.put("num_ctx", numCtx);
        return o;
    }

    private static <T> T call(java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            // 404: 모델이 없음. 다시 해도 같다.
            boolean retryable = status.is5xxServerError();
            throw new LlmException("Ollama " + status.value() + ": " + truncate(e.getResponseBodyAsString()),
                    retryable, e);
        } catch (ResourceAccessException e) {
            throw new LlmException("Ollama에 연결할 수 없음: " + e.getMessage(), true, e);
        }
    }

    private static long nanosToMs(Long nanos) {
        return nanos == null ? 0 : nanos / 1_000_000;
    }

    private static String truncate(String s) {
        return s == null ? "" : s.length() > 200 ? s.substring(0, 200) : s;
    }

    record TagsResponse(List<Tag> models) {}

    record Tag(String name) {}

    record ShowResponse(List<String> capabilities) {}

    record ChatResponse(Message message, Long total_duration, Long load_duration) {}

    record Message(String content) {}
}
