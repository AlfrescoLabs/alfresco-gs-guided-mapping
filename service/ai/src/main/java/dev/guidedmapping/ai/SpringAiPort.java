package dev.guidedmapping.ai;

import dev.guidedmapping.core.ai.AiReason;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The AI port over an OpenAI-compatible chat model (Docker Model Runner by default). The model must answer
 * with the JSON shape of {@code prompts/format.txt}; the answer is parsed here, so a broken answer gives
 * {@code invalid-output} instead of an exception.
 */
public final class SpringAiPort implements AiPort {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final ChatClient client;
    private final PromptBuilder prompts;

    public SpringAiPort(ChatClient client, PromptBuilder prompts) {
        this.client = client;
        this.prompts = prompts;
    }

    @Override
    public AiResult suggest(AiContext context) {
        return call(prompts.suggest(context));
    }

    @Override
    public AiResult chat(AiContext context, String message, List<ChatTurn> history) {
        return call(prompts.chat(context, message, history));
    }

    private AiResult call(PromptBuilder.Prompt prompt) {
        if (prompt.tooLarge()) {
            return AiResult.unavailable(AiReason.SCHEMA_TOO_LARGE);
        }
        String content;
        try {
            content = client.prompt().user(prompt.text()).call().content();
        } catch (RuntimeException e) {
            return AiResult.unavailable(reason(e));
        }
        return parse(content, prompt);
    }

    static AiResult parse(String content, PromptBuilder.Prompt prompt) {
        if (content == null) {
            return AiResult.unavailable(AiReason.INVALID_OUTPUT);
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return AiResult.unavailable(AiReason.INVALID_OUTPUT);
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(content.substring(start, end + 1));
        } catch (JacksonException e) {
            return AiResult.unavailable(AiReason.INVALID_OUTPUT);
        }
        JsonNode operations = root.path("operations");
        if (!root.path("reply").isString() || !(operations.isArray() || operations.isMissingNode())) {
            return AiResult.unavailable(AiReason.INVALID_OUTPUT);
        }
        Redaction redaction = prompt.redaction();
        List<JsonNode> list = new ArrayList<>();
        operations.forEach(operation -> list.add(redaction.reverse(operation)));
        return new AiResult(true, null, redaction.reverseText(root.path("reply").asString()), list, prompt.trimmed());
    }

    /** Timeouts give {@code timeout}; everything else (refused, unknown host, HTTP errors) {@code unreachable}. */
    static AiReason reason(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException
                    || cause instanceof TimeoutException
                    || (cause instanceof InterruptedIOException && !(cause instanceof ConnectException))
                    || String.valueOf(cause.getMessage())
                            .toLowerCase(Locale.ROOT)
                            .contains("timeout")
                    || String.valueOf(cause.getMessage())
                            .toLowerCase(Locale.ROOT)
                            .contains("timed out")) {
                return AiReason.TIMEOUT;
            }
            if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
                return AiReason.UNREACHABLE;
            }
        }
        return AiReason.UNREACHABLE;
    }
}
