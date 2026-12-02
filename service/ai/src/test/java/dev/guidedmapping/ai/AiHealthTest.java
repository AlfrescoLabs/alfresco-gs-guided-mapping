package dev.guidedmapping.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.core.ai.AiReason;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class AiHealthTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @Test
    void modelsListGivesAvailable() {
        server.stubFor(get(urlEqualTo("/engines/v1/models")).willReturn(okJson("{\"data\":[]}")));
        AiSettings settings = AiTestData.settings(server.baseUrl() + "/engines/v1", Duration.ofSeconds(5));
        AiHealth health = new AiHealth(settings);
        health.probe();
        assertThat(health.reachable()).isTrue();
        assertThat(new AiAvailability(settings, new AiStartupCheck(settings), health).available())
                .isTrue();
    }

    @Test
    void refusedConnectionGivesUnreachable() {
        AiSettings settings = AiTestData.settings("http://127.0.0.1:1/engines/v1", Duration.ofSeconds(5));
        AiHealth health = new AiHealth(settings);
        health.probe();
        assertThat(health.reachable()).isFalse();
        assertThat(new AiAvailability(settings, new AiStartupCheck(settings), health).reason())
                .isEqualTo(AiReason.UNREACHABLE);
    }
}
