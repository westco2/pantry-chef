package dev.seomyeongin.pantry.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.seomyeongin.pantry.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class AuthApiTest extends IntegrationTest {

    @Test
    void 로그인하면_세션으로_내_정보를_본다() throws Exception {
        Login me = signupAndLogin("명인");
        getAs(me, "/api/auth/me")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("명인"))
                .andExpect(jsonPath("$.household").doesNotExist());
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/api/pantry")).andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호가_틀리면_401() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nobody@test.dev","password":"wrong-password"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }

    @Test
    void CSRF_토큰이_없으면_막는다() throws Exception {
        Login me = signupAndLogin("명인");
        mvc.perform(post("/api/households").session(me.session()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"우리집"}"""))
                .andExpect(status().isForbidden());
    }

    @Test
    void 같은_이메일로_두_번_가입할_수_없다() throws Exception {
        String body = """
                {"email":"Dup@Test.dev","password":"password123","displayName":"a"}""";
        mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("Dup@Test.dev", "dup@test.dev")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }
}
