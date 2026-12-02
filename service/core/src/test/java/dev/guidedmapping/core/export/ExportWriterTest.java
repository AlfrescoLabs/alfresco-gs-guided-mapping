package dev.guidedmapping.core.export;

import static dev.guidedmapping.core.testing.States.CONTRACTS;
import static dev.guidedmapping.core.testing.States.mapping;
import static dev.guidedmapping.core.testing.States.state;
import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.core.model.MappingFile;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.WorkingState;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ExportWriterTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private final ExportWriter writer =
            new ExportWriter(Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void writesAValidFileWithoutWorkingFields() {
        WorkingState state = MAPPER.treeToValue(
                state(mapping("m-1", "Contract", CONTRACTS, "accepted", "", "")), WorkingState.class);
        MappingFile file =
                writer.write(state, "alfresco", new ConnectionInfo("Alfresco Content Services", "7.4.2", "h", "admin"));
        String json = MAPPER.writeValueAsString(file);
        assertThat(json)
                .doesNotContain("reasonKey")
                .doesNotContain("\"rev\"")
                .contains("\"generatedAt\":\"2026-12-02T10:00:00Z\"");
        assertThat(new SchemaValidator().validateExport(MAPPER.readTree(json))).isEmpty();
        assertThat(file.repository().version()).isEqualTo("7.4.2");
    }

    @Test
    void fileNameIsSanitisedAndUsesTheUtcDate() {
        assertThat(writer.fileName("Acme Alfresco!")).isEqualTo("mapping-acme-alfresco--2026-12-02.json");
    }
}
