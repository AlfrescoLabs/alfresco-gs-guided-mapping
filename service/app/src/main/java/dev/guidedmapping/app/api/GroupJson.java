package dev.guidedmapping.app.api;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.SchemaValidator;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads a list of groups from a request body, after the group schema check. */
final class GroupJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private GroupJson() {}

    /** The groups, or {@code INVALID_REQUEST} when the JSON does not match the group schema. */
    static List<Group> read(JsonNode node, SchemaValidator validator) {
        if (!validator.validateGroups(node).isEmpty()) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Groups do not match their schema");
        }
        return List.of(MAPPER.treeToValue(node, Group[].class));
    }
}
