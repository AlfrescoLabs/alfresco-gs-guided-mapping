package dev.guidedmapping.core.targets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class NamingTableLoaderTest {

    @Test
    void sampleFileGivesFourRowsWithFiveColumns() throws Exception {
        try (InputStream input = new FileInputStream("../../config/naming-table.yml")) {
            NamingTable table = NamingTableLoader.load(input, "naming-table.yml");
            assertThat(table.rows()).hasSize(4);
            assertThat(table.rows()).allSatisfy(row -> assertThat(row.values()).hasSize(5));
            assertThat(table.rows().get(0).values().get("sharepoint")).isEqualTo("Site, library and folder");
            assertThat(table.rows().get(0).hint()).isEqualTo("where an item lives");
            assertThat(table.rows().get(0).values().keySet())
                    .containsExactly("alfresco", "nuxeo", "onbase", "sharepoint", "googledrive");
        }
    }

    @Test
    void missingColumnIsRejected() {
        String yaml = "rows:\n  - { signal: Location, hint: h, alfresco: a, nuxeo: n, onbase: o, sharepoint: s }\n";
        InputStream input = new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> NamingTableLoader.load(input, "naming-table.yml"))
                .hasMessageContaining("googledrive");
    }
}
