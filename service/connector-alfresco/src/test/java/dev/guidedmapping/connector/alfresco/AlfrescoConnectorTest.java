package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AlfrescoConnectorTest {

    private final AlfrescoConnector connector = new AlfrescoConnector();

    @Test
    void createdDateIsTheContentModelProperty() {
        assertThat(connector.createdDateProperty()).isEqualTo("cm:created");
    }

    @Test
    void defaultCategoryRootsAreTheRootsOfANewRepository() {
        assertThat(connector.defaultCategoryRoots())
                .containsExactly("Regions", "Languages", "Software Document Classification", "Tags");
    }
}
