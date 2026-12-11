package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupOrigin;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class RedactionTest {

    @Test
    void operationsAndReplyRoundTrip() {
        Redaction redaction = Redaction.of(FixtureSchemas.seed(), true);
        String deep = FixtureSchemas.CONTRACTS + "/2024/Q1";
        assertThat(redaction.folder(deep)).isEqualTo(FixtureSchemas.CONTRACTS + "/2024/L1");
        assertThat(redaction.folder(FixtureSchemas.CONTRACTS)).isEqualTo(FixtureSchemas.CONTRACTS);
        assertThat(redaction.tag("signed")).isEqualTo("T1");
        assertThat(redaction.category("HR/Personnel")).isEqualTo("C2");

        JsonNode operation = JsonMapper.builder()
                .build()
                .readTree(("{'op':'add','mapping':{'id':'new-1','targetContentType':'Contract','source':"
                                + "{'type':'folder','path':'" + redaction.folder(deep) + "','includeSubfolders':true},"
                                + "'properties':[],'labels':['T1','C2']}}")
                        .replace('\'', '"'));
        redaction.reverse(operation);
        assertThat(operation.path("mapping").path("source").path("path").asString())
                .isEqualTo(deep);
        assertThat(operation.path("mapping").path("labels").get(0).asString()).isEqualTo("signed");
        assertThat(operation.path("mapping").path("labels").get(1).asString()).isEqualTo("HR/Personnel");
        assertThat(redaction.reverseText("Folder L1 holds T1 items in C2."))
                .isEqualTo("Folder Q1 holds signed items in HR/Personnel.");
    }

    @Test
    void offChangesNothing() {
        Redaction redaction = Redaction.of(FixtureSchemas.seed(), false);
        assertThat(redaction.tag("signed")).isEqualTo("signed");
        assertThat(redaction.reverseText("T1")).isEqualTo("T1");
    }

    @Test
    void groupNamesUseThePlaceholderOfTheirSourceAndWholeWords() {
        List<Group> groups = List.of(
                Group.rules("signed", List.of(new Source.TagSource("signed")), null),
                Group.rules("HR", List.of(new Source.CategorySource("HR")), null),
                new Group("signed contracts", GroupOrigin.AI, false, List.of(), null, "Because.", false),
                new Group("signed by me", GroupOrigin.USER, true, List.of(), null, null, false));
        Redaction redaction = Redaction.of(FixtureSchemas.seed(), groups, true);
        assertThat(redaction.group("signed")).isEqualTo("T1");
        assertThat(redaction.group("HR")).isEqualTo("C1");
        assertThat(redaction.group("signed contracts")).isEqualTo("T1 contracts");
        assertThat(redaction.group("signed by me")).isEqualTo("signed by me");
        assertThat(redaction.group("Contract")).isEqualTo("Contract");
    }

    @Test
    void targetsOfOperationsGetTheGroupSpellingAndProposedNamesTheRealWords() {
        List<Group> groups = List.of(Group.rules("HR", List.of(new Source.CategorySource("HR")), null));
        Redaction redaction = Redaction.of(FixtureSchemas.seed(), groups, true);
        JsonNode operation =
                JsonMapper.builder().build().readTree("{\"op\":\"add\",\"mapping\":{\"targetContentType\":\"C1\"}}");
        redaction.reverse(operation);
        assertThat(operation.path("mapping").path("targetContentType").asString())
                .isEqualTo("HR");
        assertThat(redaction.restoreGroupName("T1 contracts")).isEqualTo("signed contracts");
    }
}
