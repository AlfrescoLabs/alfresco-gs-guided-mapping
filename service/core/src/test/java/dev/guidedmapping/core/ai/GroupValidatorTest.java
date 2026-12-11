package dev.guidedmapping.core.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.check.SchemaIndex;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupOrigin;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.testing.FakeCheckContext;
import dev.guidedmapping.core.testing.FakeConnector;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GroupValidatorTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final GroupValidator validator = new GroupValidator(new SchemaValidator(), MAPPER);
    private final FakeCheckContext context = new FakeCheckContext(new FakeConnector(), FixtureSchemas.seed());

    private GroupValidator.GroupValidation validate(String json) {
        List<JsonNode> raw = new ArrayList<>();
        MAPPER.readTree(json.replace('\'', '"')).forEach(raw::add);
        return validator.validate(raw, context, new SchemaIndex(FixtureSchemas.seed()));
    }

    private static String group(String name, String source) {
        return "{'name':'" + name + "','sources':[" + source + "],'reason':'Because.'}";
    }

    private static final String CONTRACTS =
            "{'type':'folder','path':'" + FixtureSchemas.CONTRACTS + "','includeSubfolders':true}";

    @Test
    void aGroupWithoutSignalIsKeptAsAProposedGroup() {
        var result = validate("[" + group("Contract files", CONTRACTS) + "]");
        assertThat(result.dropped()).isEmpty();
        Group group = result.groups().get(0);
        assertThat(group.name()).isEqualTo("Contract files");
        assertThat(group.origin()).isEqualTo(GroupOrigin.AI);
        assertThat(group.ticked()).isFalse();
        assertThat(group.suggestionsDone()).isFalse();
        assertThat(group.reason()).isEqualTo("Because.");
        assertThat(group.sources()).containsExactly(new Source.LocationSource(FixtureSchemas.CONTRACTS, true));
    }

    @Test
    void unknownSourcesBadNamesAndBadShapesAreDropped() {
        String unknown = "{'type':'tag','tag':'missing'}";
        String property = "{'type':'property','property':'cm:author','value':'Lilian'}";
        var result = validate("[" + group("Missing", unknown) + "," + group("!!!", CONTRACTS) + ","
                + group("Authors", property) + ",{'name':'No reason','sources':[" + CONTRACTS + "]}]");
        assertThat(result.groups()).isEmpty();
        assertThat(result.dropped())
                .extracting(GroupValidator.Dropped::textKey)
                .containsExactly(
                        "groups.dropped.reference",
                        "groups.dropped.name",
                        "groups.dropped.schema",
                        "groups.dropped.schema");
    }

    @Test
    void anUnknownRepositoryTypeDropsTheGroup() {
        String withType = "{'name':'Contract files','sources':[" + CONTRACTS
                + "],'repositoryType':'acme:missing','reason':'Because.'}";
        assertThat(validate("[" + withType + "]").dropped())
                .extracting(GroupValidator.Dropped::textKey)
                .containsExactly("groups.dropped.reference");
    }
}
