package dev.guidedmapping.core.ai;

import dev.guidedmapping.core.check.CheckContext;
import dev.guidedmapping.core.check.ReferenceChecker;
import dev.guidedmapping.core.check.SchemaIndex;
import dev.guidedmapping.core.model.GroupNames;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.Sources;
import dev.guidedmapping.core.model.WorkingMapping;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks AI operations with the same rules as every other edit: the {@code aiMapping} schema, then the
 * reference check against the schema read (no connector lookups), then the target content type name.
 * In suggest mode, only adds for the groups of the set and updates of the cards of the run are kept.
 * Invalid operations are dropped and listed; checkable doubts are reported as "not sure" signals.
 */
public final class OperationValidator {

    public static final String INVALID_SCHEMA = "ai.invalid.schema";
    public static final String INVALID_REFERENCE = "ai.invalid.reference";
    public static final String INVALID_UNKNOWN_ID = "ai.invalid.unknownId";
    public static final String INVALID_OUTSIDE_SET = "ai.invalid.outsideSet";
    public static final String INVALID_NAME = "ai.invalid.name";

    /** Suggest gets a set of groups and the cards of the run; chat may change any mapping. */
    public enum Mode {
        SUGGEST,
        CHAT
    }

    private final SchemaValidator schemaValidator;
    private final JsonMapper mapper;

    public OperationValidator(SchemaValidator schemaValidator, JsonMapper mapper) {
        this.schemaValidator = schemaValidator;
        this.mapper = mapper;
    }

    public record Invalid(JsonNode operation, String textKey) {}

    public record NotSure(String mappingId, String signal) {}

    public record Result(List<Operation> operations, List<Invalid> invalid, List<NotSure> notSure) {}

    /**
     * @param raw the operations as the model wrote them
     * @param context the connection; only its schema and lookup cache are used
     * @param current the mappings of the request, for {@code update}, {@code delete} and {@code move} ids
     * @param trimmed true when the prompt did not hold the whole schema
     * @param mode suggest or chat
     * @param set suggest only: the names of the groups of the request; null means empty
     * @param runMappingIds suggest only: the ids of the rule cards of the run; null means empty
     */
    public Result validate(
            List<JsonNode> raw,
            CheckContext context,
            List<WorkingMapping> current,
            boolean trimmed,
            Mode mode,
            List<String> set,
            Set<String> runMappingIds) {
        SchemaIndex index = new SchemaIndex(context.schema());
        ReferenceChecker checker = new ReferenceChecker(context, index, false);
        List<String> groupSet = set == null ? List.of() : set;
        Set<String> runIds = runMappingIds == null ? Set.of() : runMappingIds;
        Set<String> ids = new HashSet<>();
        Map<String, String> targets = new HashMap<>();
        current.forEach(mapping -> {
            ids.add(mapping.id());
            targets.put(mapping.id(), mapping.targetContentType());
        });
        List<Operation> operations = new ArrayList<>();
        List<Invalid> invalid = new ArrayList<>();
        List<NotSure> notSure = new ArrayList<>();
        boolean droppedOther = false;
        for (JsonNode node : raw) {
            String problem = mode == Mode.SUGGEST
                    ? suggestProblem(node, checker, ids, targets, groupSet, runIds)
                    : problem(node, checker, ids);
            if (problem == null) {
                problem = nameProblem(node);
            }
            if (problem != null) {
                invalid.add(new Invalid(node, problem));
                droppedOther |= !problem.equals(INVALID_OUTSIDE_SET) && !problem.equals(INVALID_NAME);
                continue;
            }
            Operation operation = mapper.treeToValue(node, Operation.class);
            operations.add(operation);
            switch (operation) {
                case Operation.AddOp add -> {
                    ids.add(add.mapping().id());
                    if (nameOnly(add.mapping(), index)) {
                        notSure.add(new NotSure(add.mapping().id(), "name-only"));
                    }
                }
                case Operation.DeleteOp delete -> ids.remove(delete.id());
                default -> {}
            }
        }
        if (droppedOther) {
            notSure.add(new NotSure(null, "dropped-references"));
        }
        if (trimmed) {
            notSure.add(new NotSure(null, "trimmed-schema"));
        }
        return new Result(List.copyOf(operations), List.copyOf(invalid), List.copyOf(notSure));
    }

    /**
     * Suggest mode: {@code delete} and {@code move} are outside the request; {@code add} and {@code update}
     * get the normal checks, then the set filter. A kept operation gets the spelling of its group.
     */
    private String suggestProblem(
            JsonNode node,
            ReferenceChecker checker,
            Set<String> ids,
            Map<String, String> targets,
            List<String> set,
            Set<String> runIds) {
        String op = node.path("op").asString("");
        if (op.equals("delete") || op.equals("move")) {
            return INVALID_OUTSIDE_SET;
        }
        String problem = problem(node, checker, ids);
        if (problem != null) {
            return problem;
        }
        String target = node.path("mapping").path("targetContentType").asString("");
        Optional<String> spelling =
                set.stream().filter(name -> GroupNames.same(name, target)).findFirst();
        if (spelling.isEmpty()) {
            return INVALID_OUTSIDE_SET;
        }
        if (op.equals("update")) {
            String id = node.path("id").asString("");
            if (!runIds.contains(id) || !GroupNames.same(targets.getOrDefault(id, ""), target)) {
                return INVALID_OUTSIDE_SET;
            }
        }
        ((ObjectNode) node.path("mapping")).put("targetContentType", spelling.get());
        return null;
    }

    /** The text key of the first problem of one operation, or null when it is valid. */
    private String problem(JsonNode node, ReferenceChecker checker, Set<String> ids) {
        String op = node.path("op").asString("");
        switch (op) {
            case "add", "update" -> {
                if (op.equals("update") && !ids.contains(node.path("id").asString(""))) {
                    return INVALID_UNKNOWN_ID;
                }
                JsonNode mapping = node.path("mapping");
                Sources.addSignal(mapping.path("source"));
                if (!mapping.isObject()
                        || !schemaValidator.validateAiMapping(mapping).isEmpty()) {
                    return INVALID_SCHEMA;
                }
                AiMapping parsed;
                try {
                    parsed = mapper.treeToValue(mapping, AiMapping.class);
                } catch (RuntimeException e) {
                    return INVALID_SCHEMA;
                }
                return references(parsed, checker) ? null : INVALID_REFERENCE;
            }
            case "delete" -> {
                return ids.contains(node.path("id").asString("")) ? null : INVALID_UNKNOWN_ID;
            }
            case "move" -> {
                if (!node.path("toIndex").isInt() || node.path("toIndex").asInt() < 0) {
                    return INVALID_SCHEMA;
                }
                return ids.contains(node.path("id").asString("")) ? null : INVALID_UNKNOWN_ID;
            }
            default -> {
                return INVALID_SCHEMA;
            }
        }
    }

    /** An add or update whose target content type name breaks the name rules. */
    private static String nameProblem(JsonNode node) {
        String op = node.path("op").asString("");
        if (!op.equals("add") && !op.equals("update")) {
            return null;
        }
        String target = node.path("mapping").path("targetContentType").asString("");
        return GroupNames.valid(target) ? null : INVALID_NAME;
    }

    private static boolean references(AiMapping mapping, ReferenceChecker checker) {
        if (!checker.source(mapping.source()).found()) {
            return false;
        }
        for (PropertyRow row : mapping.properties()) {
            if (row.markedGenerated() || checker.property(row.sourceProperty()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** An added mapping that rests only on its source name being the group name. */
    private static boolean nameOnly(AiMapping mapping, SchemaIndex index) {
        if (!mapping.properties().isEmpty()) {
            return false;
        }
        String name = sourceName(mapping.source(), index);
        return !GroupNames.key(name).isEmpty() && GroupNames.same(name, mapping.targetContentType());
    }

    private static String sourceName(Source source, SchemaIndex index) {
        return switch (source) {
            case Source.LocationSource location -> lastSegment(location.path());
            case Source.TypeSource type ->
                index.type(type.contentType()).map(item -> item.title()).orElse(type.contentType());
            case Source.TagSource tag -> tag.tag();
            case Source.CategorySource category -> lastSegment(category.path());
            case Source.PropertySource property -> "";
        };
    }

    private static String lastSegment(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }
}
