package dev.guidedmapping.core.targets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.model.DataType;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TargetTypesLoaderTest {

    private static InputStream text(String yaml) {
        return new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void sampleFileLoads() throws Exception {
        try (InputStream input = new FileInputStream("../../config/targets.yml")) {
            TargetTypes targets = TargetTypesLoader.load(input, "targets.yml");
            assertThat(targets.all())
                    .extracting(TargetType::name)
                    .containsExactly("Contract", "Invoice", "HR document");
            TargetType contract = targets.byName("Contract").orElseThrow();
            assertThat(contract.repositoryTypes()).containsExactly("acme:contract");
            assertThat(contract.properties()).hasSize(6);
            assertThat(contract.properties().get(0).dataType()).isEqualTo(DataType.DATETIME);
        }
    }

    @Test
    void missingNameNamesTheLine() {
        InputStream input = getClass().getResourceAsStream("/targets/invalid-missing-name.yml");
        assertThatThrownBy(() -> TargetTypesLoader.load(input, "targets.yml"))
                .hasMessage("targets.yml line 4: missing key 'name'");
    }

    @Test
    void unknownDataTypeIsRejected() {
        String yaml = "targets:\n  - name: A\n    properties:\n      - { name: a, title: A, dataType: money }\n";
        assertThatThrownBy(() -> TargetTypesLoader.load(text(yaml), "targets.yml"))
                .hasMessageContaining("unknown dataType 'money'");
    }

    @Test
    void duplicateTargetNamesAreRejected() {
        String yaml = "targets:\n  - name: A\n    properties: []\n  - name: A\n    properties: []\n";
        assertThatThrownBy(() -> TargetTypesLoader.load(text(yaml), "targets.yml"))
                .hasMessageContaining("duplicate target name 'A'");
    }

    @Test
    void synonymsAndRepositoryTypesDefaultToEmpty() {
        TargetTypes targets =
                TargetTypesLoader.load(text("targets:\n  - name: A\n    properties: []\n"), "targets.yml");
        assertThat(targets.all().get(0).synonyms()).isEmpty();
        assertThat(targets.all().get(0).repositoryTypes()).isEmpty();
    }
}
