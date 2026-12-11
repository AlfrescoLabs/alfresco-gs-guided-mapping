package dev.guidedmapping.core.suggest;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import org.junit.jupiter.api.Test;

class TargetPropertyNamesTest {

    private static PropertyItem property(String qname, String title) {
        return new PropertyItem(qname, title, DataType.STRING, "d:text", PropertyOwner.common(), "true");
    }

    @Test
    void titleInLowerCamelCase() {
        assertThat(TargetPropertyNames.of(property("cm:created", "Created Date")))
                .isEqualTo("createdDate");
        assertThat(TargetPropertyNames.of(property("acme:x", "Invoice date (net)")))
                .isEqualTo("invoiceDateNet");
    }

    @Test
    void withoutATitleTheLocalPartAsIs() {
        assertThat(TargetPropertyNames.of(property("acme:invoiceDate", "acme:invoiceDate")))
                .isEqualTo("invoiceDate");
    }

    @Test
    void aTitleWithoutAsciiLettersFallsBackToTheLocalPart() {
        assertThat(TargetPropertyNames.of(property("acme:keiyaku", "\u5951\u7d04")))
                .isEqualTo("keiyaku");
    }
}
