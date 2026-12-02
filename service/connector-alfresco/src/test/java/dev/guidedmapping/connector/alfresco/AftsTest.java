package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AftsTest {

    @Test
    void quotesAndBackslashesAreEscaped() {
        assertThat(Afts.quote("a \"b\" c\\d")).isEqualTo("\"a \\\"b\\\" c\\\\d\"");
    }

    @Test
    void categoryPathIsEncoded() {
        assertThat(Afts.categoryMembers("HR/Personnel"))
                .isEqualTo("PATH:\"/cm:categoryRoot/cm:generalclassifiable/cm:HR/cm:Personnel//member\"");
    }

    @Test
    void spaceAndLeadingDigitAreEncoded() {
        assertThat(Afts.iso9075("HR files")).isEqualTo("HR_x0020_files");
        assertThat(Afts.iso9075("2024")).isEqualTo("_x0032_024");
    }
}
