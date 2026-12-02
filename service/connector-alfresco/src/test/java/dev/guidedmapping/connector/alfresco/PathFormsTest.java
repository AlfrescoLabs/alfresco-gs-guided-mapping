package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PathFormsTest {

    private static final String STORED = "/Sites/legal/documentLibrary/Contracts/2024";

    @Test
    void storedToDisplayAndBack() {
        assertThat(PathForms.display(STORED)).isEqualTo("legal / Contracts / 2024");
        assertThat(PathForms.toStored("legal / Contracts / 2024")).isEqualTo(STORED);
        assertThat(PathForms.toStored(STORED)).isEqualTo(STORED);
    }

    @Test
    void companyHomeIsStripped() {
        assertThat(PathForms.fromSearchPath("/Company Home/Sites/legal/documentLibrary"))
                .isEqualTo("/Sites/legal/documentLibrary");
    }

    @Test
    void relativePathAndDepth() {
        assertThat(PathForms.toRelativePath(STORED)).isEqualTo("Sites/legal/documentLibrary/Contracts/2024");
        assertThat(PathForms.depth(STORED)).isEqualTo(2);
    }

    @Test
    void sharedRoot() {
        assertThat(PathForms.display("/Shared/Policies")).isEqualTo("Shared / Policies");
        assertThat(PathForms.toStored("Shared / Policies")).isEqualTo("/Shared/Policies");
        assertThat(PathForms.depth("/Shared/Policies")).isEqualTo(1);
    }
}
