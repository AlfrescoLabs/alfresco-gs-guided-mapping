package dev.guidedmapping.core.model;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.targets.TargetType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContentTypeRowTest {

    private static TargetType target(String name, List<String> synonyms, List<String> repositoryTypes) {
        return new TargetType(name, synonyms, repositoryTypes, List.of());
    }

    @Test
    void explicitRepositoryTypeWins() {
        PropertyRow row = ContentTypeRow.build(
                target("Contract", List.of(), List.of("acme:agreement")), List.of("acme:contract"));
        assertThat(row.sourceProperty()).isEqualTo("acme:agreement");
        assertThat(row.targetProperty()).isEqualTo("contentType");
        assertThat(row.markedGenerated()).isTrue();
    }

    @Test
    void linkedByName() {
        PropertyRow row =
                ContentTypeRow.build(target("Invoice", List.of(), List.of()), List.of("acme:contract", "acme:invoice"));
        assertThat(row.sourceProperty()).isEqualTo("acme:invoice");
    }

    @Test
    void severalLinksTakeTheFirstQName() {
        PropertyRow row = ContentTypeRow.build(
                target("Invoice", List.of("bill"), List.of()), List.of("zeta:invoice", "acme:bill", "beta:invoice"));
        assertThat(row.sourceProperty()).isEqualTo("acme:bill");
    }

    @Test
    void noLinkUsesTheTargetName() {
        PropertyRow row =
                ContentTypeRow.build(target("HR document", List.of("personnel"), List.of()), List.of("acme:contract"));
        assertThat(row.sourceProperty()).isEqualTo("HR document");
    }
}
