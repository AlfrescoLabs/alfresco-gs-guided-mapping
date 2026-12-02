package dev.guidedmapping.app.security;

import static dev.guidedmapping.app.ApiTestSupport.connectionJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeConnectorConfig.class)
class CsrfTest {

    @Autowired
    MockMvc mvc;

    @Test
    void postWithoutTokenIsForbidden() throws Exception {
        mvc.perform(post("/api/connections")
                        .header("Host", "localhost")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(connectionJson("https://alfresco.acme.com", FakeConnector.PASSWORD, false)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void postWithTheCookieValueInTheHeaderSucceeds() throws Exception {
        ApiTestSupport.Client client = ApiTestSupport.start(mvc);
        assertThat(client.csrfCookie()).isNotNull();
        mvc.perform(post("/api/connections")
                        .header("Host", "localhost")
                        .session(client.session())
                        .cookie(client.csrfCookie())
                        .header("X-XSRF-TOKEN", client.csrfCookie().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(connectionJson("https://alfresco.acme.com", FakeConnector.PASSWORD, false)))
                .andExpect(status().isCreated());
    }

    @Test
    void securityHeadersAreSet() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/config")
                        .header("Host", "localhost"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Content-Security-Policy", SecurityConfig.CSP));
    }
}
