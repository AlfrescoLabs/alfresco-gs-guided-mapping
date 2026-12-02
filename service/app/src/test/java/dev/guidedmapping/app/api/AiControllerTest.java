package dev.guidedmapping.app.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.guidedmapping.ai.AiAvailability;
import dev.guidedmapping.ai.AiContext;
import dev.guidedmapping.ai.AiHealth;
import dev.guidedmapping.ai.AiPort;
import dev.guidedmapping.ai.AiResult;
import dev.guidedmapping.ai.AiSettings;
import dev.guidedmapping.ai.AiStartupCheck;
import dev.guidedmapping.ai.ChatTurn;
import dev.guidedmapping.app.ApiTestSupport;
import dev.guidedmapping.app.FakeConnectorConfig;
import dev.guidedmapping.core.ai.AiReason;
import dev.guidedmapping.core.testing.FakeConnector;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({FakeConnectorConfig.class, AiControllerTest.FakeAi.class})
class AiControllerTest {

    /** A port that records its context and answers with fixed operations. */
    static class RecordingPort implements AiPort {
        final List<AiContext> contexts = new ArrayList<>();
        final List<String> messages = new ArrayList<>();
        List<JsonNode> operations = List.of();

        @Override
        public AiResult suggest(AiContext context) {
            contexts.add(context);
            return new AiResult(true, null, "Here you go.", operations, false);
        }

        @Override
        public AiResult chat(AiContext context, String message, List<ChatTurn> history) {
            contexts.add(context);
            messages.add(message);
            return new AiResult(true, null, "The flag means no items were found.", List.of(), false);
        }
    }

    /** Availability that the test switches on and off. */
    static class SwitchableAvailability extends AiAvailability {
        AiReason reason;

        SwitchableAvailability() {
            super(settings(), new AiStartupCheck(settings()), new AiHealth(settings()));
        }

        private static AiSettings settings() {
            return new AiSettings("http://x/v1", "m", "", 16384, 8000, 4000, Duration.ofSeconds(1), false, "p");
        }

        @Override
        public AiReason reason() {
            return reason;
        }
    }

    @TestConfiguration
    static class FakeAi {
        @Bean
        @Primary
        RecordingPort recordingPort() {
            return new RecordingPort();
        }

        @Bean
        @Primary
        SwitchableAvailability switchableAvailability() {
            return new SwitchableAvailability();
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    RecordingPort port;

    @Autowired
    SwitchableAvailability availability;

    private ApiTestSupport.Client client;
    private String connectionId;

    @BeforeEach
    void connect() throws Exception {
        port.contexts.clear();
        port.messages.clear();
        port.operations = List.of();
        availability.reason = null;
        client = ApiTestSupport.start(mvc);
        String body = post(
                        "/api/connections",
                        ApiTestSupport.connectionJson("https://alfresco.acme.com", FakeConnector.PASSWORD, false))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        connectionId = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        post("/api/connections/" + connectionId + "/schema", "{}").andExpect(status().isOk());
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

    private String request(String extra) {
        return "{\"connectionId\":\"" + connectionId + "\",\"revision\":2,\"mappingRevs\":{\"k-1\":1},"
                + "\"state\":{\"formatVersion\":1,\"mappings\":[]},"
                + "\"flags\":[{\"mappingId\":\"m-1\",\"code\":\"F1\",\"textKey\":\"flag.F1.estimate\",\"params\":{}}]"
                + extra + "}";
    }

    @Test
    void flagsReachTheContextAndOperationsAreValidated() throws Exception {
        JsonMapper mapper = JsonMapper.builder().build();
        port.operations = List.of(
                mapper.readTree("{\"op\":\"add\",\"mapping\":{\"id\":\"new-1\",\"targetContentType\":\"Invoice\","
                        + "\"source\":{\"type\":\"folder\",\"path\":\"/Sites/finance/documentLibrary/Invoices\","
                        + "\"includeSubfolders\":true},\"properties\":[{\"sourceProperty\":\"acme:vendor\","
                        + "\"targetProperty\":\"vendor\",\"dataType\":\"string\"}]}}"),
                mapper.readTree("{\"op\":\"delete\",\"id\":\"m-7\"}"));
        post("/api/ai/suggest", request(""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.reply").value("Here you go."))
                .andExpect(jsonPath("$.operations", hasSize(1)))
                .andExpect(jsonPath("$.operations[0].op").value("add"))
                .andExpect(jsonPath("$.operations[0].mapping.source.signal").value("location"))
                .andExpect(jsonPath("$.invalid[0].textKey").value("ai.invalid.unknownId"))
                .andExpect(jsonPath("$.notSure[0].signal").value("dropped-references"));
        AiContext context = port.contexts.getFirst();
        org.assertj.core.api.Assertions.assertThat(context.flags())
                .extracting(AiContext.FlagInfo::code)
                .containsExactly("F1");
        org.assertj.core.api.Assertions.assertThat(context.counts().locations()).isEqualTo(5);
    }

    @Test
    void chatPassesTheMessage() throws Exception {
        post(
                        "/api/ai/chat",
                        request(
                                ",\"message\":\"Explain the flags.\",\"history\":[{\"role\":\"user\",\"text\":\"hi\"}]"))
                .andExpect(jsonPath("$.reply").value("The flag means no items were found."));
        org.assertj.core.api.Assertions.assertThat(port.messages).containsExactly("Explain the flags.");
    }

    @Test
    void anUnavailableAiAnswersWithItsReason() throws Exception {
        availability.reason = AiReason.NOT_CONFIGURED;
        post("/api/ai/suggest", request(""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value("not-configured"))
                .andExpect(jsonPath("$.operations", hasSize(0)));
        org.assertj.core.api.Assertions.assertThat(port.contexts).isEmpty();
    }

    @Test
    void unknownConnectionAndNoSchema() throws Exception {
        post("/api/ai/suggest", request("").replace(connectionId, "nope"))
                .andExpect(jsonPath("$.code").value("UNKNOWN_CONNECTION"));
    }
}
