package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CategoryReaderTest {

    @Test
    void searchPathBecomesCategoryPath() {
        assertThat(CategoryReader.categoryPath("/categories/General/HR", "Personnel"))
                .isEqualTo("HR/Personnel");
        assertThat(CategoryReader.categoryPath("/categories/General", "HR")).isEqualTo("HR");
    }
}
