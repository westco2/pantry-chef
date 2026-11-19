package dev.seomyeongin.pantry.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.seomyeongin.pantry.TestcontainersConfiguration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 실제 PostgreSQL(Testcontainers) 위에서 HTTP 요청부터 DB까지 확인한다. 테스트마다 새 사용자를 만든다.
 * 모델은 {@link FakeLlmClient}로 바꿔 끼운다.
 */
@SpringBootTest(properties = {
        "pantry.ai.worker.enabled=false",       // 테스트가 워커를 직접 돌린다 (drain)
        "pantry.upload-dir=build/test-uploads"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FakeLlmConfiguration.class})
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;

    /** 로그인한 사용자. session을 요청에 붙여 쓴다. */
    public record Login(long userId, MockHttpSession session) {}

    protected Login signupAndLogin(String displayName) throws Exception {
        String email = "u-" + UUID.randomUUID() + "@test.dev";
        String body = """
                {"email":"%s","password":"password123","displayName":"%s"}""".formatted(email, displayName);
        String created = mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long userId = ((Number) JsonPath.read(created, "$.id")).longValue();
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}""".formatted(email)))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
        return new Login(userId, session);
    }

    /** 가구를 만들고 초대 코드를 돌려준다. */
    protected String createHousehold(Login login, String name) throws Exception {
        String res = postJson(login, "/api/households", """
                {"name":"%s"}""".formatted(name)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.inviteCode");
    }

    protected ResultActions postJson(Login login, String url, String json) throws Exception {
        return mvc.perform(post(url).session(login.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions patchJson(Login login, String url, String json) throws Exception {
        return mvc.perform(patch(url).session(login.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions putJson(Login login, String url, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
                .session(login.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions getAs(Login login, String url) throws Exception {
        return mvc.perform(get(url).session(login.session()));
    }

    protected ResultActions deleteAs(Login login, String url) throws Exception {
        return mvc.perform(delete(url).session(login.session()).with(csrf()));
    }

    /** 영수증 사진 올리기. modelId가 null이면 보내지 않는다. */
    protected ResultActions uploadReceipt(Login login, byte[] image, Long modelId) throws Exception {
        var req = multipart("/api/receipts").file(new MockMultipartFile("image", "receipt.jpg", "image/jpeg", image));
        if (modelId != null) req.param("modelId", modelId.toString());
        return mvc.perform(req.session(login.session()).with(csrf()));
    }

    /** JPEG 매직 넘버만 맞춘 가짜 사진. 가짜 모델은 내용을 보지 않는다. */
    protected static byte[] fakeJpeg() {
        return new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F'};
    }

    protected static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    protected static long longAt(ResultActions result, String path) throws Exception {
        return ((Number) JsonPath.read(body(result), path)).longValue();
    }

    protected long ingredientId(Login login, String name) throws Exception {
        return longAt(getAs(login, "/api/ingredients?q=" + name), "$[0].id");
    }

    /** 새 재료를 사전에 등록하고 id를 돌려준다. */
    protected long createIngredient(Login login, String name, String unitType, Integer shelfLifeDays) throws Exception {
        return idOf(postJson(login, "/api/ingredients", """
                {"name":"%s","category":"기타","unitType":"%s","defaultShelfLifeDays":%s}"""
                .formatted(name, unitType, shelfLifeDays)).andExpect(status().isCreated()));
    }

    protected long addLot(Login login, long ingredientId, String qty, String unit, String expiresAt) throws Exception {
        String expires = expiresAt == null ? "null" : "\"" + expiresAt + "\"";
        return idOf(postJson(login, "/api/pantry/lots", """
                {"ingredientId":%d,"qty":%s,"unit":"%s","expiresAt":%s}""".formatted(ingredientId, qty, unit, expires))
                .andExpect(status().isCreated()));
    }

    protected static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
}
