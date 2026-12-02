package dev.guidedmapping.core.model;

import static dev.guidedmapping.core.model.Fixtures.MAPPER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.model.DataType;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorkingStateJsonTest {

    private static final String STATE = """
            {"formatVersion":1,"repository":{"connector":"alfresco","product":"Alfresco Content Services","version":"7.4.2"},
             "mappings":[
              {"id":"m-1","targetContentType":"Contract",
               "source":{"signal":"location","type":"folder","path":"/Sites/legal/documentLibrary/Contracts","includeSubfolders":true},
               "properties":[{"sourceProperty":"acme:contract","targetProperty":"contentType","dataType":"string","generated":true},
                             {"sourceProperty":"cm:created","targetProperty":"createdDate","dataType":"datetime","format":"yyyy-MM-dd'T'HH:mm:ssXXX"}],
               "acceptedFlags":[{"code":"F1","subject":{"source":{"signal":"location","type":"folder","path":"/Sites/legal/documentLibrary/Contracts","includeSubfolders":true}},"acceptedAt":"2026-12-01T09:58:00Z"}],
               "status":"accepted","reasonKey":"reason.location","reasonParams":{"source":"legal / Contracts","target":"Contract"},"editedBy":null,"rev":2},
              {"id":"m-2","targetContentType":"Contract",
               "source":{"signal":"property","type":"property","property":"cm:author","value":"Lilian"},
               "properties":[{"sourceProperty":"acme:contract","targetProperty":"contentType","dataType":"string","generated":true}],
               "acceptedFlags":[],"status":"suggested","reasonKey":"reason.edited","editedBy":"user","rev":1},
              {"id":"m-3","targetContentType":"Invoice",
               "source":{"signal":"type","type":"contentType","contentType":"acme:invoice"},
               "properties":[{"sourceProperty":"acme:invoice","targetProperty":"contentType","dataType":"string","generated":true}],
               "acceptedFlags":[],"status":"accepted","reasonKey":"reason.type","rev":0},
              {"id":"m-4","targetContentType":"HR document",
               "source":{"signal":"label","type":"tag","tag":"personnel"},
               "properties":[{"sourceProperty":"HR document","targetProperty":"contentType","dataType":"string","generated":true}],
               "acceptedFlags":[],"status":"accepted","reasonKey":"reason.tag","rev":0}
             ]}
            """;

    @Test
    void workingStateRoundTripsToAValidExport() {
        WorkingState state = MAPPER.readValue(STATE, WorkingState.class);
        assertThat(state.repository().connector()).isEqualTo("alfresco");
        assertThat(state.mappings()).hasSize(4);
        WorkingMapping first = state.mappings().get(0);
        assertThat(first.status()).isEqualTo(ReviewStatus.ACCEPTED);
        assertThat(first.reasonParams()).containsEntry("target", "Contract");
        assertThat(first.acceptedFlags().get(0).subject()).isEqualTo(new FlagSubject.SourceSubject(first.source()));
        assertThat(state.mappings().get(1).status()).isEqualTo(ReviewStatus.SUGGESTED);
        assertThat(state.mappings().get(1).source()).isEqualTo(new Source.PropertySource("cm:author", "Lilian"));

        List<Mapping> mappings =
                state.mappings().stream().map(WorkingMapping::toMapping).toList();
        assertThat(mappings.get(0).userRows()).singleElement().satisfies(row -> {
            assertThat(row.dataType()).isEqualTo(DataType.DATETIME);
            assertThat(row.markedGenerated()).isFalse();
        });
        MappingFile file =
                new MappingFile(MappingFile.FORMAT_VERSION, "2026-12-02T10:00:00Z", state.repository(), mappings);
        String json = MAPPER.writeValueAsString(file);

        assertThat(json).doesNotContain("reasonKey").doesNotContain("status");
        assertThat(new SchemaValidator().validateExport(MAPPER.readTree(json))).isEmpty();
    }

    @Test
    void workingStateJsonIsValidWorkingState() {
        assertThat(new SchemaValidator().validateWorking(MAPPER.readTree(STATE)))
                .isEmpty();
    }

    @Test
    void flagsThatCannotBeAcceptedFailToRead() {
        String flag = "{\"code\":\"F0\",\"subject\":{},\"acceptedAt\":\"x\"}";
        assertThatThrownBy(() -> MAPPER.readValue(flag, AcceptedFlag.class)).hasMessageContaining("F0");
    }

    @Test
    void propertyRowFactoryIsNotGenerated() {
        PropertyRow row = PropertyRow.of("acme:vendor", "vendor", DataType.STRING, null);
        assertThat(row.markedGenerated()).isFalse();
        assertThat(MAPPER.writeValueAsString(row)).doesNotContain("generated").doesNotContain("format");
    }
}
