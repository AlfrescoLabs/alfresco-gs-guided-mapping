package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.ai.AiReason;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class AiStartupCheckTest {

    private static AiSettings settings(int input, int output) {
        return new AiSettings("http://x/v1", "m", "", 16384, input, output, Duration.ofSeconds(1), false, "p");
    }

    @Test
    void budgetWithinTheContextPasses() {
        assertThat(new AiStartupCheck(settings(8000, 4000)).withinBudget()).isTrue();
    }

    @Test
    void budgetAboveTheContextTurnsTheAiOff() {
        AiSettings settings = settings(8000, 10000);
        AiStartupCheck check = new AiStartupCheck(settings);
        assertThat(check.withinBudget()).isFalse();
        AiAvailability availability = new AiAvailability(settings, check, new AiHealth(settings));
        assertThat(availability.reason()).isEqualTo(AiReason.BUDGET_EXCEEDED);
        assertThat(AiConfig.createPort(settings, check)
                        .suggest(AiTestData.context(false))
                        .reason())
                .isEqualTo(AiReason.BUDGET_EXCEEDED);
    }
}
