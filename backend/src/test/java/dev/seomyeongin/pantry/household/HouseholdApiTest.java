package dev.seomyeongin.pantry.household;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.seomyeongin.pantry.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class HouseholdApiTest extends IntegrationTest {

    @Test
    void 초대_코드로_두_사람이_같은_가구에_들어간다() throws Exception {
        Login owner = signupAndLogin("명인");
        Login partner = signupAndLogin("짝꿍");
        String code = createHousehold(owner, "우리집");

        postJson(partner, "/api/households/join", """
                {"inviteCode":"%s"}""".formatted(code.toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"))
                .andExpect(jsonPath("$.members[1].displayName").value("짝꿍"));

        getAs(partner, "/api/auth/me").andExpect(jsonPath("$.household.name").value("우리집"));
    }

    @Test
    void 가구는_하나만_가질_수_있다() throws Exception {
        Login me = signupAndLogin("명인");
        createHousehold(me, "우리집");
        postJson(me, "/api/households", """
                {"name":"두번째"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_IN_HOUSEHOLD"));
    }

    @Test
    void 없는_초대_코드는_404() throws Exception {
        Login me = signupAndLogin("명인");
        postJson(me, "/api/households/join", """
                {"inviteCode":"NOPE2345"}""")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
    }

    @Test
    void 가구가_없으면_냉장고를_쓸_수_없다() throws Exception {
        Login me = signupAndLogin("명인");
        getAs(me, "/api/pantry")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOUSEHOLD_REQUIRED"));
    }
}
