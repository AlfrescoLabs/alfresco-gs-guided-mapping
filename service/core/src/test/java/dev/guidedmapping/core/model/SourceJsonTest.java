package dev.guidedmapping.core.model;

import static dev.guidedmapping.core.model.Fixtures.MAPPER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SourceJsonTest {

    @Test
    void signalIsWritten() {
        String json = MAPPER.writeValueAsString(new Source.CategorySource("HR/Personnel"));
        assertThat(json).contains("\"signal\":\"label\"").contains("\"type\":\"category\"");
    }

    @Test
    void signalIsIgnoredOnRead() {
        Source source =
                MAPPER.readValue("{\"signal\":\"whatever\",\"type\":\"tag\",\"tag\":\"personnel\"}", Source.class);
        assertThat(source).isEqualTo(new Source.TagSource("personnel"));
    }

    @Test
    void unknownTypeIsRejected() {
        assertThatThrownBy(() -> MAPPER.readValue("{\"type\":\"site\",\"site\":\"legal\"}", Source.class))
                .isInstanceOf(Exception.class);
    }

    @Test
    void locationRoundTrip() {
        Source source = new Source.LocationSource("/Sites/legal/documentLibrary/Contracts", true);
        assertThat(MAPPER.readValue(MAPPER.writeValueAsString(source), Source.class))
                .isEqualTo(source);
    }
}
