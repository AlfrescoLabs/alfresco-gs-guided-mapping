package dev.guidedmapping.core.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GroupNamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"Contract", "HR document", "Contract EMEA", "Vertrag", "\u5951\u7d04"})
    void validNames(String name) {
        assertThat(GroupNames.valid(name)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " Contract", "Contract ", "!!!", "-", "..."})
    void invalidNames(String name) {
        assertThat(GroupNames.valid(name)).isFalse();
    }

    @Test
    void namesLongerThanOneHundredCharactersAreInvalid() {
        assertThat(GroupNames.valid("a".repeat(100))).isTrue();
        assertThat(GroupNames.valid("a".repeat(101))).isFalse();
    }

    @Test
    void cleanTrimsAndCuts() {
        assertThat(GroupNames.clean("  Contract  ")).isEqualTo("Contract");
        assertThat(GroupNames.clean("a".repeat(150))).hasSize(100);
        assertThat(GroupNames.clean(null)).isEmpty();
    }

    @Test
    void sameKeyMeansSameGroup() {
        assertThat(GroupNames.same("Contract", "contracts")).isTrue();
        assertThat(GroupNames.same("acme:contract", "Contract")).isTrue();
        assertThat(GroupNames.same("Contract", "Invoice")).isFalse();
        List<Group> groups = List.of(Group.rules("Contract", List.of(), "acme:contract"));
        assertThat(GroupNames.find(groups, "CONTRACTS")).isPresent();
        assertThat(GroupNames.find(groups, "Invoice")).isEmpty();
    }
}
