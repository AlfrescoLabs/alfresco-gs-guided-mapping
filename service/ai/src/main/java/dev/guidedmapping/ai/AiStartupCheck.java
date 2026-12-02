package dev.guidedmapping.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Input plus output budget must fit the model context; otherwise the AI is off (the app still starts). */
public final class AiStartupCheck {

    private static final Logger LOG = LoggerFactory.getLogger(AiStartupCheck.class);

    private final boolean withinBudget;

    public AiStartupCheck(AiSettings settings) {
        this.withinBudget = settings.inputTokens() + settings.outputTokens() <= settings.contextTokens();
        if (settings.configured() && !withinBudget) {
            LOG.warn(
                    "AI turned off: AI_INPUT_TOKENS {} + AI_OUTPUT_TOKENS {} exceed AI_CONTEXT_TOKENS {}",
                    settings.inputTokens(),
                    settings.outputTokens(),
                    settings.contextTokens());
        }
    }

    public boolean withinBudget() {
        return withinBudget;
    }
}
