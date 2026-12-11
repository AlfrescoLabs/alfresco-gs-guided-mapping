package dev.guidedmapping.core.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ContentTypeRowTest {

    private static final Source CONTRACTS = new Source.LocationSource("/Sites/legal/documentLibrary/Contracts", true);

    private static Group group(String name, String repositoryType) {
        return Group.rules(name, List.of(), repositoryType);
    }

    @Test
    void aTypeSourceWins() {
        PropertyRow row = ContentTypeRow.build(
                "Contract", new Source.TypeSource("acme:agreement"), List.of(group("Contract", "acme:contract")));
        assertThat(row.sourceProperty()).isEqualTo("acme:agreement");
        assertThat(row.targetProperty()).isEqualTo("contentType");
        assertThat(row.markedGenerated()).isTrue();
    }

    @Test
    void otherwiseTheRepositoryTypeOfTheGroup() {
        PropertyRow row = ContentTypeRow.build("contracts", CONTRACTS, List.of(group("Contract", "acme:contract")));
        assertThat(row.sourceProperty()).isEqualTo("acme:contract");
    }

    @Test
    void withoutARepositoryTypeTheTargetNameIsUsed() {
        assertThat(ContentTypeRow.build("HR document", CONTRACTS, List.of(group("HR document", null)))
                        .sourceProperty())
                .isEqualTo("HR document");
        assertThat(ContentTypeRow.build("Typed", CONTRACTS, List.of()).sourceProperty())
                .isEqualTo("Typed");
    }
}
