package dev.seomyeongin.pantry.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 실제 PostgreSQL(Testcontainers) 위에서 HTTP 요청부터 DB까지 확인한다. 테스트마다 새 사용자를 만든다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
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

    protected ResultActions getAs(Login login, String url) throws Exception {
        return mvc.perform(get(url).session(login.session()));
    }

    protected static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }
}
