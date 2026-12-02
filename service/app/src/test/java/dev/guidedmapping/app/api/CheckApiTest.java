package dev.guidedmapping.app.api;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeConnectorConfig.class)
class CheckApiTest {

    private static final String CONTRACTS =
            "{\"signal\":\"location\",\"type\":\"folder\",\"path\":\"/Sites/legal/documentLibrary/Contracts\",\"includeSubfolders\":true}";

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeConnector connector;

    private ApiTestSupport.Client client;
    private String connectionId;

    @BeforeEach
    void connect() throws Exception {
        client = ApiTestSupport.start(mvc);
        String body = post(
                        "/api/connections",
                        ApiTestSupport.connectionJson("https://alfresco.acme.com", FakeConnector.PASSWORD, false))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        connectionId = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
    }

    private ResultActions post(String path, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .header("Host", "localhost")
                .session(client.session())
                .cookie(client.csrfCookie())
                .header("X-XSRF-TOKEN", client.csrfCookie().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String state(String status) {
        return "{\"formatVersion\":1,\"mappings\":[{\"id\":\"m-1\",\"targetContentType\":\"Contract\",\"source\":"
                + CONTRACTS
                + ",\"properties\":[{\"sourceProperty\":\"x\",\"targetProperty\":\"contentType\",\"dataType\":\"string\",\"generated\":true}],"
                + "\"acceptedFlags\":[],\"status\":\"" + status + "\",\"reasonKey\":\"reason.manual\",\"rev\":1}]}";
    }

    private String check(String mode, String status) {
        return "{\"connectionId\":\"" + connectionId + "\",\"revision\":3,\"mode\":\"" + mode
                + "\",\"earlierSources\":[],\"state\":" + state(status) + "}";
    }

    @Test
    void beforeASchemaReadEndpointsGiveNoSchema() throws Exception {
        post("/api/connections/" + connectionId + "/suggestions", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_SCHEMA"));
        post("/api/check", check("review", "accepted"))
                .andExpect(jsonPath("$.code").value("NO_SCHEMA"));
        post("/api/connections/" + connectionId + "/lookup", "{\"kind\":\"location\",\"value\":\"x\"}")
                .andExpect(jsonPath("$.code").value("NO_SCHEMA"));
    }

    @Test
    void schemaCountsAndSuggestions() throws Exception {
        post("/api/connections/" + connectionId + "/schema", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.locations").value(5))
                .andExpect(jsonPath("$.counts.types").value(2))
                .andExpect(jsonPath("$.counts.properties").value(15))
                .andExpect(jsonPath("$.counts.labels").value(4));
        post("/api/connections/" + connectionId + "/suggestions", "{}")
                .andExpect(jsonPath("$.mappings", hasSize(3)))
                .andExpect(jsonPath("$.mappings[0].id").value("new-1"))
                .andExpect(jsonPath("$.mappings[0].status").value("suggested"));
    }

    @Test
    void lookupIsCachedAndReportsNotFound() throws Exception {
        post("/api/connections/" + connectionId + "/schema", "{}");
        post("/api/connections/" + connectionId + "/lookup", "{\"kind\":\"tag\",\"value\":\"missing\"}")
                .andExpect(jsonPath("$.found").value(false));
        post("/api/connections/" + connectionId + "/lookup", "{\"kind\":\"site\",\"value\":\"x\"}")
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void checkReviewAndExportModes() throws Exception {
        post("/api/connections/" + connectionId + "/schema", "{}");
        post("/api/check", check("review", "suggested"))
                .andExpect(jsonPath("$.revision").value(3))
                .andExpect(jsonPath("$.sampleId").doesNotExist())
                .andExpect(jsonPath("$.mappings[0].flags[0].code").value("F0"));
        post("/api/check", check("export", "accepted"))
                .andExpect(jsonPath("$.sampleId").value("sample-seed"))
                .andExpect(jsonPath("$.sampleSize").value(60))
                .andExpect(jsonPath("$.mappings[0].descriptionKey").value("export.description.location"));
    }

    @Test
    void secondSampleWithinTheCooldownIsRefused() throws Exception {
        post("/api/sample", "{\"connectionId\":\"" + connectionId + "\"}").andExpect(status().isOk());
        post("/api/sample", "{\"connectionId\":\"" + connectionId + "\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("SAMPLE_COOLDOWN"))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());
    }

    @Test
    void unknownConnectionIsNotFound() throws Exception {
        post("/api/check", check("review", "accepted").replace(connectionId, "nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UNKNOWN_CONNECTION"));
    }

    @Test
    void exportIsBlockedByOpenFlagsAndOtherwiseWritesTheFile() throws Exception {
        post("/api/connections/" + connectionId + "/schema", "{}");
        connector.count(
                "location|/Sites/legal/documentLibrary/Contracts|",
                new dev.guidedmapping.connector.api.model.CountResult.Exact(30));
        String blocked = check("export", "suggested").replace(",\"mode\":\"export\"", "");
        post("/api/export", blocked)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXPORT_BLOCKED"))
                .andExpect(jsonPath("$.openFlags").value(1))
                .andExpect(jsonPath("$.flags[0].code").value("F0"));
        String clean = check("export", "accepted").replace(",\"mode\":\"export\"", "");
        post("/api/export", clean)
                .andExpect(status().isOk())
                .andExpect(header().string(
                                "Content-Disposition", startsWith("attachment; filename=\"mapping-acme-alfresco-")))
                .andExpect(jsonPath("$.formatVersion").value(1))
                .andExpect(jsonPath("$.repository.connector").value("fake"))
                .andExpect(
                        jsonPath("$.mappings[0].properties[0].sourceProperty").value("acme:contract"))
                .andExpect(jsonPath("$.mappings[0].status").doesNotExist());
    }
}
