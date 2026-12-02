package dev.guidedmapping.core.targets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.core.suggest.NameNormaliser;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class YamlTreeTest {

    private static InputStream text(String yaml) {
        return new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rootMustBeAMapping() {
        assertThatThrownBy(() -> TargetTypesLoader.load(text("- a\n- b\n"), "targets.yml"))
                .hasMessage("targets.yml line 1: the file must hold a mapping");
    }

    @Test
    void targetsMustBeAList() {
        assertThatThrownBy(() -> TargetTypesLoader.load(text("targets: nothing\n"), "targets.yml"))
                .hasMessageContaining("key 'targets' must be a list");
    }

    @Test
    void targetMustBeAMapping() {
        assertThatThrownBy(() -> TargetTypesLoader.load(text("targets:\n  - just text\n"), "targets.yml"))
                .hasMessageContaining("a target must be a mapping");
    }

    @Test
    void nameMustNotBeBlank() {
        assertThatThrownBy(() ->
                        TargetTypesLoader.load(text("targets:\n  - name: ''\n    properties: []\n"), "targets.yml"))
                .hasMessageContaining("key 'name' must be a non-empty text");
    }

    @Test
    void synonymsMustBeTexts() {
        String yaml = "targets:\n  - name: A\n    synonyms: [[x]]\n    properties: []\n";
        assertThatThrownBy(() -> TargetTypesLoader.load(text(yaml), "targets.yml"))
                .hasMessageContaining("items of 'synonyms' must be texts");
    }

    @Test
    void lookupByNameAndNameMatching() {
        TargetTypes targets = TargetTypesLoader.load(
                text("targets:\n  - name: HR document\n    synonyms: [personnel]\n    properties: []\n"),
                "targets.yml");
        assertThat(targets.byName("HR document")).isPresent();
        assertThat(targets.byName("Missing")).isEmpty();
        TargetType hr = targets.all().get(0);
        assertThat(hr.matchesName(NameNormaliser.normalise("Personnel"))).isTrue();
        assertThat(hr.matchesName("")).isFalse();
        assertThat(new TargetType("X", List.of(), List.of(), List.of()).matchesName("y"))
                .isFalse();
        assertThat(NameNormaliser.normalise(null)).isEmpty();
    }
}
