package dev.guidedmapping.core.suggest;

import static dev.guidedmapping.core.suggest.NameNormaliser.normalise;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NameNormaliserTest {

    @Test
    void pluralAndCase() {
        assertThat(normalise("Contracts")).isEqualTo(normalise("contract"));
    }

    @Test
    void qnamePrefixIsDropped() {
        assertThat(normalise("acme:invoice")).isEqualTo("invoice");
    }

    @Test
    void wordsAreCompared() {
        assertThat(normalise("HR files")).isEqualTo(normalise("hr file"));
    }

    @Test
    void iesBecomesY() {
        assertThat(normalise("Categories")).isEqualTo("category");
    }

    @Test
    void shortWordsKeepTheirS() {
        assertThat(normalise("bus")).isEqualTo("bus");
    }

    @Test
    void camelCaseIsSplit() {
        assertThat(normalise("createdDate")).isEqualTo(normalise("Created Date"));
    }
}
