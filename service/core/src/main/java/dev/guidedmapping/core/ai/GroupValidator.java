package dev.guidedmapping.core.ai;

import dev.guidedmapping.core.check.CheckContext;
import dev.guidedmapping.core.check.ReferenceChecker;
import dev.guidedmapping.core.check.SchemaIndex;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupNames;
import dev.guidedmapping.core.model.GroupOrigin;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.Sources;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the groups the AI proposes, after their real names were restored: the {@code aiGroup} schema, the
 * name rules, and that every source and the repository type exist in the schema read. Valid groups become
 * proposed groups (origin {@code ai}, not ticked); the others are dropped with a reason.
 */
public final class GroupValidator {

    public static final String DROPPED_SCHEMA = "groups.dropped.schema";
    public static final String DROPPED_REFERENCE = "groups.dropped.reference";
    public static final String DROPPED_NAME = "groups.dropped.name";

    private final SchemaValidator schemaValidator;
    private final JsonMapper mapper;

    public GroupValidator(SchemaValidator schemaValidator, JsonMapper mapper) {
        this.schemaValidator = schemaValidator;
        this.mapper = mapper;
    }

    public record Dropped(String name, String textKey) {}

    public record GroupValidation(List<Group> groups, List<Dropped> dropped) {}

    public GroupValidation validate(List<JsonNode> raw, CheckContext context, SchemaIndex index) {
        ReferenceChecker checker = new ReferenceChecker(context, index, false);
        List<Group> groups = new ArrayList<>();
        List<Dropped> dropped = new ArrayList<>();
        for (JsonNode node : raw) {
            String name = node.path("name").asString("");
            node.path("sources").forEach(Sources::addSignal);
            if (!node.isObject() || !schemaValidator.validateAiGroup(node).isEmpty()) {
                dropped.add(new Dropped(name, DROPPED_SCHEMA));
                continue;
            }
            if (!GroupNames.valid(name)) {
                dropped.add(new Dropped(name, DROPPED_NAME));
                continue;
            }
            List<Source> sources = new ArrayList<>();
            boolean found = true;
            for (JsonNode sourceNode : node.path("sources")) {
                Source source = mapper.treeToValue(sourceNode, Source.class);
                found &= checker.source(source).found();
                sources.add(source);
            }
            String repositoryType = node.path("repositoryType").asString(null);
            if (repositoryType != null && index.type(repositoryType).isEmpty()) {
                found = false;
            }
            if (!found) {
                dropped.add(new Dropped(name, DROPPED_REFERENCE));
                continue;
            }
            groups.add(new Group(
                    name,
                    GroupOrigin.AI,
                    false,
                    sources,
                    repositoryType,
                    node.path("reason").asString(null),
                    false));
        }
        return new GroupValidation(List.copyOf(groups), List.copyOf(dropped));
    }
}
