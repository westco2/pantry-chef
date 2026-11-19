package dev.seomyeongin.pantry.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class OllamaClientTest {

    @Test
    void 기본_모델만_오래_남겨_두고_나머지는_Ollama_기본값() {
        var client = new OllamaClient(new AiProperties("http://localhost:1", "gemma4:26b", null, 2,
                Duration.ofMinutes(30), true, 32768));
        assertThat(client.keepAliveFor("gemma4:26b")).isEqualTo("1800s");
        assertThat(client.keepAliveFor("gemma4:31b")).isEqualTo("5m");
    }
}
