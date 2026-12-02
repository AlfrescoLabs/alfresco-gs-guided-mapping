package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.ai.AiReason;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class AiConfigTest {

    @Test
    void noBaseUrlGivesNotConfigured() {
        AiSettings settings = AiTestData.settings("", Duration.ofSeconds(5));
        AiPort port = AiConfig.createPort(settings, new AiStartupCheck(settings));
        assertThat(port).isInstanceOf(DisabledAiPort.class);
        assertThat(port.suggest(AiTestData.context(false)).reason()).isEqualTo(AiReason.NOT_CONFIGURED);
    }

    @Test
    void apiRootEndsInV1() {
        assertThat(AiTestData.settings("http://model-runner.docker.internal/engines/v1/", Duration.ZERO)
                        .apiRoot())
                .isEqualTo("http://model-runner.docker.internal/engines/v1");
        assertThat(AiTestData.settings("http://localhost:12434/engines", Duration.ZERO)
                        .apiRoot())
                .isEqualTo("http://localhost:12434/engines/v1");
    }

    @Test
    void missingKeyUsesThePlaceholder() {
        assertThat(AiTestData.settings("http://x", Duration.ZERO).effectiveApiKey())
                .isEqualTo("not-needed");
    }

    @Test
    void aConfiguredUrlGivesTheRealPort() {
        AiSettings settings = AiTestData.settings("http://localhost:1/engines/v1", Duration.ofSeconds(5));
        assertThat(AiConfig.createPort(settings, new AiStartupCheck(settings))).isInstanceOf(SpringAiPort.class);
    }
}
