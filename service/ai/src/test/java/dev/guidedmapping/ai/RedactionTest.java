package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.testing.FixtureSchemas;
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
}
