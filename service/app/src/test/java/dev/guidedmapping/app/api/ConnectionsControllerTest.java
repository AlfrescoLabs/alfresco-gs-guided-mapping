package dev.guidedmapping.app.api;

import static dev.guidedmapping.app.ApiTestSupport.connectionJson;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.guidedmapping.app.ApiTestSupport;
import dev.guidedmapping.app.FakeConnectorConfig;
import dev.guidedmapping.core.testing.FakeConnector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeConnectorConfig.class)
class ConnectionsControllerTest {

    @Autowired
    MockMvc mvc;

    private ApiTestSupport.Client client;

    @BeforeEach
    void start() throws Exception {
        client = ApiTestSupport.start(mvc);
    }

    private MockHttpServletRequestBuilder withClient(MockHttpServletRequestBuilder request) {
        return request.header("Host", "localhost")
                .session(client.session())
                .cookie(client.csrfCookie())
                .header("X-XSRF-TOKEN", client.csrfCookie().getValue());
    }

    private ResultActions add(String baseUrl, String password, boolean allowInsecure) throws Exception {
        return mvc.perform(withClient(post("/api/connections"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(connectionJson(baseUrl, password, allowInsecure)));
    }

    @Test
    void successReturnsTheConnection() throws Exception {
        add("https://alfresco.acme.com/alfresco/", FakeConnector.PASSWORD, false)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.identity").value("fake|https://alfresco.acme.com|admin"))
                .andExpect(jsonPath("$.name").value("Acme Alfresco"))
                .andExpect(jsonPath("$.product").value("Alfresco Content Services"))
                .andExpect(jsonPath("$.readAs").value("admin"))
                .andExpect(jsonPath("$.warnings", empty()));
        mvc.perform(withClient(get("/api/connections"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void wrongPasswordGivesSignInFailed() throws Exception {
        add("https://alfresco.acme.com", "wrong", false)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("SIGN_IN_FAILED"))
                .andExpect(jsonPath("$.textKey").value("error.signInFailed"));
    }

    @Test
    void httpNeedsConfirmation() throws Exception {
        add("http://alfresco.acme.com", FakeConnector.PASSWORD, false)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INSECURE_HTTP_NOT_CONFIRMED"));
    }

    @Test
    void localhostGivesTheLoopbackWarning() throws Exception {
        add("http://localhost:8080", FakeConnector.PASSWORD, true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warnings", contains("loopback-host", "insecure-http")));
    }

    @Test
    void sameIdentityReplacesTheConnection() throws Exception {
        add("https://h", FakeConnector.PASSWORD, false).andExpect(status().isCreated());
        add("https://h/alfresco", FakeConnector.PASSWORD, false).andExpect(status().isCreated());
        mvc.perform(withClient(get("/api/connections"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void queryInBaseUrlIsInvalid() throws Exception {
        add("https://h/?x=1", FakeConnector.PASSWORD, false)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void missingFieldsAreInvalid() throws Exception {
        mvc.perform(withClient(post("/api/connections"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void unknownConnectorIsInvalid() throws Exception {
        mvc.perform(withClient(post("/api/connections"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(connectionJson("https://h", "x", false).replace("\"fake\"", "\"nuxeo\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void deleteRemovesAndUnknownIdIsNotFound() throws Exception {
        String body = add("https://h", FakeConnector.PASSWORD, false)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        mvc.perform(withClient(delete("/api/connections/" + id))).andExpect(status().isNoContent());
        mvc.perform(withClient(delete("/api/connections/" + id)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UNKNOWN_CONNECTION"));
    }

    @Test
    void configListsConnectorsTargetsAndNamingTable() throws Exception {
        mvc.perform(withClient(get("/api/config")))
                .andExpect(jsonPath("$.connectors[0].id").value("fake"))
                .andExpect(jsonPath("$.connectors[0].namingColumn").value("alfresco"))
                .andExpect(jsonPath("$.targets[0].name").value("Contract"))
                .andExpect(jsonPath("$.namingTable", hasSize(4)))
                .andExpect(jsonPath("$.ai.available").value(false))
                .andExpect(jsonPath("$.ai.reason").value("not-configured"))
                .andExpect(jsonPath("$.limits.maxFolders").value(2000));
    }
}
