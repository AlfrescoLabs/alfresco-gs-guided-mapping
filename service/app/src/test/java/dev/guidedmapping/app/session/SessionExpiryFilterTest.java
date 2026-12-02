package dev.guidedmapping.app.session;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.guidedmapping.app.ApiTestSupport;
import dev.guidedmapping.app.FakeConnectorConfig;
import dev.guidedmapping.core.testing.FakeConnector;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeConnectorConfig.class)
class SessionExpiryFilterTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor expiredSession() {
        return request -> {
            request.setRequestedSessionId("gone");
            request.setRequestedSessionIdValid(false);
            return request;
        };
    }

    @Test
    void expiredSessionGivesSessionExpired() throws Exception {
        mvc.perform(post("/api/check").header("Host", "localhost").with(csrf()).with(expiredSession()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    void configPassesWithAnExpiredSession() throws Exception {
        mvc.perform(get("/api/config").header("Host", "localhost").with(expiredSession()))
                .andExpect(status().isOk());
    }

    @Test
    void connectPassesWithAnExpiredSession() throws Exception {
        mvc.perform(post("/api/connections")
                        .header("Host", "localhost")
                        .with(csrf())
                        .with(expiredSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ApiTestSupport.connectionJson("https://h", FakeConnector.PASSWORD, false)))
                .andExpect(status().isCreated());
    }

    @Test
    void noSessionIdPasses() throws Exception {
        mvc.perform(get("/api/connections").header("Host", "localhost")).andExpect(status().isOk());
    }
}
