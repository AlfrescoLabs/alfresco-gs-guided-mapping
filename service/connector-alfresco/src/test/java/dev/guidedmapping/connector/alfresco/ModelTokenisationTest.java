package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModelTokenisationTest {

    @Test
    void seedModelGivesCountryNotTokenised() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/seed/acme-model.xml")) {
            Map<String, String> result = new HashMap<>();
            ModelTokenisation.parse(new String(input.readAllBytes(), StandardCharsets.UTF_8), result);
            assertThat(result).containsEntry("acme:country", "false").containsEntry("acme:vendor", "true");
            assertThat(result).doesNotContainKey("acme:amount");
        }
    }
}
