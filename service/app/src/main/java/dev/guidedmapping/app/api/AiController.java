package dev.guidedmapping.app.api;

import dev.guidedmapping.ai.AiAvailability;
import dev.guidedmapping.ai.AiContext;
import dev.guidedmapping.ai.AiGroupContext;
import dev.guidedmapping.ai.AiGroupsResult;
import dev.guidedmapping.ai.AiPort;
import dev.guidedmapping.ai.AiResult;
import dev.guidedmapping.ai.AiSettings;
import dev.guidedmapping.ai.ChatTurn;
import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.ai.AiReason;
import dev.guidedmapping.core.ai.GroupValidator;
import dev.guidedmapping.core.ai.OperationValidator;
import dev.guidedmapping.core.check.CheckService;
import dev.guidedmapping.core.check.SchemaIndex;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.WorkingState;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/ai/groups}, {@code POST /api/ai/suggest} and {@code POST /api/ai/chat}. Every answer is
 * validated like every other edit; the browser drops operations on mappings that changed after the request
 * was sent.
 */
@RestController
public class AiController {

    private final AiPort port;
    private final AiAvailability availability;
    private final AiSettings settings;
    private final OperationValidator validator;
    private final GroupValidator groupValidator;
    private final SchemaValidator schemaValidator;
    private final CheckService checkService;

    public AiController(
            AiPort port,
            AiAvailability availability,
            AiSettings settings,
            OperationValidator validator,
            GroupValidator groupValidator,
            SchemaValidator schemaValidator,
            CheckService checkService) {
        this.port = port;
        this.availability = availability;
        this.settings = settings;
        this.validator = validator;
        this.groupValidator = groupValidator;
        this.schemaValidator = schemaValidator;
        this.checkService = checkService;
    }

    @PostMapping("/api/ai/groups")
    public Dtos.AiGroupsResponse groups(@Valid @RequestBody Dtos.AiGroupsRequest body, HttpServletRequest request) {
        List<Group> groups = GroupJson.read(body.groups(), schemaValidator);
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        RepositorySchema schema = state.schema();
        AiReason reason = availability.reason();
        if (reason != null) {
            return Dtos.AiGroupsResponse.unavailable(reason);
        }
        AiGroupsResult result =
                port.groups(new AiGroupContext(schema, AiContext.Counts.of(schema), groups, settings.redactNames()));
        if (!result.available()) {
            return Dtos.AiGroupsResponse.unavailable(result.reason());
        }
        GroupValidator.GroupValidation checked =
                groupValidator.validate(result.groups(), state, new SchemaIndex(schema));
        return new Dtos.AiGroupsResponse(
                true,
                null,
                checked.groups(),
                checked.dropped().stream()
                        .map(item -> new Dtos.AiGroupDropped(item.name(), item.textKey()))
                        .toList(),
                result.trimmed());
    }

    @PostMapping("/api/ai/suggest")
    public Dtos.AiResponse suggest(@Valid @RequestBody Dtos.AiRequest body, HttpServletRequest request) {
        return run(body, request, OperationValidator.Mode.SUGGEST);
    }

    @PostMapping("/api/ai/chat")
    public Dtos.AiResponse chat(@Valid @RequestBody Dtos.AiRequest body, HttpServletRequest request) {
        return run(body, request, OperationValidator.Mode.CHAT);
    }

    private Dtos.AiResponse run(Dtos.AiRequest body, HttpServletRequest request, OperationValidator.Mode mode) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        RepositorySchema schema = state.schema();
        WorkingState working = checkService.validated(body.state(), schema);
        AiReason reason = availability.reason();
        if (reason != null) {
            return Dtos.AiResponse.unavailable(reason);
        }
        boolean suggest = mode == OperationValidator.Mode.SUGGEST;
        List<String> set = suggest && body.set() != null ? body.set() : List.of();
        List<String> runIds = suggest && body.runMappingIds() != null ? body.runMappingIds() : List.of();
        AiContext context = new AiContext(
                schema,
                AiContext.Counts.of(schema),
                working.groups().stream().filter(Group::ticked).toList(),
                set,
                runIds,
                working.mappings(),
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
        AiResult result = suggest
                ? port.suggest(context)
                : port.chat(
                        context,
                        body.message(),
                        (body.history() == null ? List.<Dtos.AiTurn>of() : body.history())
                                .stream()
                                        .map(turn -> new ChatTurn(turn.role(), turn.text()))
                                        .toList());
        if (!result.available()) {
            return Dtos.AiResponse.unavailable(result.reason());
        }
        OperationValidator.Result checked = validator.validate(
                result.operations(), state, working.mappings(), result.trimmed(), mode, set, new HashSet<>(runIds));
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
