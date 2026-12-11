package dev.guidedmapping.core.targets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.core.suggest.NameNormaliser;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** The YAML helpers, through the naming table loader. */
class YamlTreeTest {

    private static InputStream text(String yaml) {
        return new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rootMustBeAMapping() {
        assertThatThrownBy(() -> NamingTableLoader.load(text("- a\n- b\n"), "naming-table.yml"))
                .hasMessage("naming-table.yml line 1: the file must hold a mapping");
    }

    @Test
    void rowsMustBeAList() {
        assertThatThrownBy(() -> NamingTableLoader.load(text("rows: nothing\n"), "naming-table.yml"))
                .hasMessageContaining("key 'rows' must be a list");
    }

    @Test
    void rowMustBeAMapping() {
        assertThatThrownBy(() -> NamingTableLoader.load(text("rows:\n  - just text\n"), "naming-table.yml"))
                .hasMessageContaining("a row must be a mapping");
    }

    @Test
    void valuesMustNotBeBlank() {
        String yaml = "rows:\n  - { signal: '', hint: h, alfresco: a, nuxeo: n, onbase: o, sharepoint: s,"
                + " googledrive: g }\n";
        assertThatThrownBy(() -> NamingTableLoader.load(text(yaml), "naming-table.yml"))
                .hasMessageContaining("key 'signal' must be a non-empty text");
    }

    @Test
    void normaliserIgnoresNull() {
        assertThat(NameNormaliser.normalise(null)).isEmpty();
    }
}
