package dev.guidedmapping.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.core.ai.AiReason;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.json.JsonMapper;

class SpringAiPortTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String PATH = "/engines/v1/chat/completions";

    private static String completion(String content) {
        String quoted = JsonMapper.builder().build().writeValueAsString(content);
        return "{\"id\":\"c1\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"ai/gpt-oss\","
                + "\"choices\":[{\"index\":0,\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":"
                + quoted + "}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}";
    }

    private static AiPort port(Duration timeout) {
        AiSettings settings = AiTestData.settings(server.baseUrl() + "/engines/v1", timeout);
        return AiConfig.createPort(settings, new AiStartupCheck(settings));
    }

    @Test
    void validOutput() {
        server.stubFor(
                post(urlEqualTo(PATH))
                        .willReturn(
                                aResponse()
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(
                                                completion(
                                                        "```json\n{\"reply\":\"One more mapping.\",\"operations\":[{\"op\":\"delete\",\"id\":\"m-1\"}]}\n```"))));
        AiResult result = port(Duration.ofSeconds(10)).suggest(AiTestData.context(false));
        assertThat(result.available()).isTrue();
        assertThat(result.reply()).isEqualTo("One more mapping.");
        assertThat(result.operations()).hasSize(1);
        server.verify(postRequestedFor(urlEqualTo(PATH))
                .withRequestBody(matchingJsonPath("$.model", equalTo("ai/gpt-oss")))
                .withRequestBody(matchingJsonPath("$.reasoning_effort", equalTo("low"))));
    }

    @Test
    void groupsAnswerGetsTheRealNamesBack() {
        server.stubFor(post(urlEqualTo(PATH))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(completion("{\"groups\":[{\"name\":\"T1 contracts\","
                                + "\"sources\":[{\"type\":\"tag\",\"tag\":\"T1\"}],"
                                + "\"reason\":\"Items tagged T1.\"}]}"))));
        AiGroupsResult result =
                port(Duration.ofSeconds(10)).groups(AiTestData.groupContext(true, AiTestData.ruleGroups()));
        assertThat(result.available()).isTrue();
        assertThat(result.groups()).singleElement().satisfies(group -> {
            assertThat(group.path("name").asString()).isEqualTo("signed contracts");
            assertThat(group.path("reason").asString()).isEqualTo("Items tagged signed.");
            assertThat(group.path("sources").get(0).path("tag").asString()).isEqualTo("signed");
        });
    }

    @Test
    void aGroupsAnswerWithoutAGroupListIsInvalid() {
        server.stubFor(post(urlEqualTo(PATH))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(completion("{\"reply\":\"No groups.\"}"))));
        assertThat(port(Duration.ofSeconds(10))
                        .groups(AiTestData.groupContext(false, AiTestData.ruleGroups()))
                        .reason())
                .isEqualTo(AiReason.INVALID_OUTPUT);
    }

    @Test
    void invalidJsonGivesInvalidOutput() {
        server.stubFor(post(urlEqualTo(PATH))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(completion("I think you should map contracts."))));
        assertThat(port(Duration.ofSeconds(10))
                        .suggest(AiTestData.context(false))
                        .reason())
                .isEqualTo(AiReason.INVALID_OUTPUT);
    }

    @Test
    void slowReplyGivesTimeout() {
        server.stubFor(post(urlEqualTo(PATH))
                .willReturn(aResponse()
                        .withFixedDelay(3000)
                        .withHeader("Content-Type", "application/json")
                        .withBody(completion("{\"reply\":\"late\",\"operations\":[]}"))));
        assertThat(port(Duration.ofSeconds(1))
                        .suggest(AiTestData.context(false))
                        .reason())
                .isEqualTo(AiReason.TIMEOUT);
    }

    @Test
    void refusedConnectionGivesUnreachable() {
        AiSettings settings = AiTestData.settings("http://127.0.0.1:1/engines/v1", Duration.ofSeconds(5));
        AiPort port = AiConfig.createPort(settings, new AiStartupCheck(settings));
        assertThat(port.suggest(AiTestData.context(false)).reason()).isEqualTo(AiReason.UNREACHABLE);
    }
}
