package dev.guidedmapping.app.api;

import dev.guidedmapping.ai.AiAvailability;
import dev.guidedmapping.ai.AiContext;
import dev.guidedmapping.ai.AiPort;
import dev.guidedmapping.ai.AiResult;
import dev.guidedmapping.ai.AiSettings;
import dev.guidedmapping.ai.ChatTurn;
import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.ai.AiReason;
import dev.guidedmapping.core.ai.OperationValidator;
import dev.guidedmapping.core.check.CheckService;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetTypes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/ai/suggest} and {@code POST /api/ai/chat}. The answer is validated like every other edit;
 * the browser drops operations on mappings that changed after the request was sent.
 */
@RestController
public class AiController {

    private final AiPort port;
    private final AiAvailability availability;
    private final AiSettings settings;
    private final OperationValidator validator;
    private final CheckService checkService;
    private final TargetTypes targets;

    public AiController(
            AiPort port,
            AiAvailability availability,
            AiSettings settings,
            OperationValidator validator,
            CheckService checkService,
            TargetTypes targets) {
        this.port = port;
        this.availability = availability;
        this.settings = settings;
        this.validator = validator;
        this.checkService = checkService;
        this.targets = targets;
    }

    @PostMapping("/api/ai/suggest")
    public Dtos.AiResponse suggest(@Valid @RequestBody Dtos.AiRequest body, HttpServletRequest request) {
        return run(body, request, false);
    }

    @PostMapping("/api/ai/chat")
    public Dtos.AiResponse chat(@Valid @RequestBody Dtos.AiRequest body, HttpServletRequest request) {
        return run(body, request, true);
    }

    private Dtos.AiResponse run(Dtos.AiRequest body, HttpServletRequest request, boolean chat) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        RepositorySchema schema = state.schema();
        List<WorkingMapping> mappings =
                checkService.validated(body.state(), schema).mappings();
        AiReason reason = availability.reason();
        if (reason != null) {
            return Dtos.AiResponse.unavailable(reason);
        }
        AiContext context = new AiContext(
                schema,
                new AiContext.Counts(
                        schema.locations().size(),
                        schema.types().size(),
                        schema.properties().size(),
                        schema.tags().size() + schema.categories().size()),
                targets.all(),
                mappings,
                (body.flags() == null ? List.<Dtos.AiFlag>of() : body.flags())
                        .stream()
                                .map(flag -> new AiContext.FlagInfo(
                                        flag.mappingId(),
                                        flag.code(),
                                        flag.textKey(),
                                        flag.params() == null ? Map.of() : flag.params(),
                                        flag.text()))
                                .toList(),
                settings.redactNames());
        AiResult result = chat
                ? port.chat(
                        context,
                        body.message(),
                        (body.history() == null ? List.<Dtos.AiTurn>of() : body.history())
                                .stream()
                                        .map(turn -> new ChatTurn(turn.role(), turn.text()))
                                        .toList())
                : port.suggest(context);
        if (!result.available()) {
            return Dtos.AiResponse.unavailable(result.reason());
        }
        OperationValidator.Result checked = validator.validate(result.operations(), state, mappings, result.trimmed());
        return new Dtos.AiResponse(
                true,
                null,
                result.reply(),
                checked.operations(),
                checked.invalid().stream()
                        .map(item -> new Dtos.AiInvalid(item.operation(), item.textKey()))
                        .toList(),
                checked.notSure().stream()
                        .map(item -> new Dtos.AiNotSure(item.mappingId(), item.signal()))
                        .toList());
    }
}
