package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * The AI beans. The application provides {@link AiSettings}. Without a base URL the port is a
 * {@link DisabledAiPort}; the plain Spring AI library is used, so no Spring AI auto-configuration runs.
 */
@Configuration
public class AiConfig {

    @Bean
    public AiStartupCheck aiStartupCheck(AiSettings settings) {
        return new AiStartupCheck(settings);
    }

    @Bean
    public AiHealth aiHealth(AiSettings settings) {
        return new AiHealth(settings);
    }

    @Bean
    public AiAvailability aiAvailability(AiSettings settings, AiStartupCheck startupCheck, AiHealth health) {
        return new AiAvailability(settings, startupCheck, health);
    }

    @Bean
    public AiHealthProbe aiHealthProbe(AiHealth health) {
        return new AiHealthProbe(health);
    }

    @Bean
    public AiPort aiPort(AiSettings settings, AiStartupCheck startupCheck) {
        return createPort(settings, startupCheck);
    }

    static AiPort createPort(AiSettings settings, AiStartupCheck startupCheck) {
        if (!settings.configured()) {
            return new DisabledAiPort(AiReason.NOT_CONFIGURED);
        }
        if (!startupCheck.withinBudget()) {
            return new DisabledAiPort(AiReason.BUDGET_EXCEEDED);
        }
        return new SpringAiPort(ChatClient.create(chatModel(settings)), new PromptBuilder(settings.inputTokens()));
    }

    static OpenAiChatModel chatModel(AiSettings settings) {
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .baseUrl(settings.apiRoot())
                .apiKey(settings.effectiveApiKey())
                .model(settings.model())
                .timeout(settings.timeout())
                .maxRetries(0)
                .maxTokens(settings.outputTokens())
                .reasoningEffort("low")
                .build();
        return OpenAiChatModel.builder().options(options).build();
    }

    /** Runs the health probe at startup and then every 60 s. */
    public static class AiHealthProbe {

        private final AiHealth health;

        AiHealthProbe(AiHealth health) {
            this.health = health;
        }

        @Scheduled(initialDelay = 0, fixedDelay = 60_000)
        public void probe() {
            health.probe();
        }
    }
}
