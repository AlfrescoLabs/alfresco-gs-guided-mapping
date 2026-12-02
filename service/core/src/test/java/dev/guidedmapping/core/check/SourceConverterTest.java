package dev.guidedmapping.core.check;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.core.model.Source;
import org.junit.jupiter.api.Test;

class SourceConverterTest {

    @Test
    void keyHasNoNodeId() {
        Source location = new Source.LocationSource("/Sites/a/documentLibrary/B", true);
        assertThat(SourceConverter.neutral(location, "node-1", null).key()).isEqualTo(SourceConverter.key(location));
        assertThat(SourceConverter.neutral(location, "node-1", null).nodeId()).isEqualTo("node-1");
    }

    @Test
    void propertySourceCarriesTypeAndNormalisedValue() {
        PropertyItem amount = new PropertyItem(
                "acme:amount",
                "Amount",
                DataType.DECIMAL,
                "d:double",
                new PropertyOwner(PropertyOwner.Kind.TYPE, "acme:invoice"),
                "true");
        NeutralSource neutral = SourceConverter.neutral(new Source.PropertySource("acme:amount", "1.50"), null, amount);
        assertThat(neutral.property()).isEqualTo("acme:amount");
        assertThat(neutral.value()).isEqualTo("1.50");
        assertThat(neutral.dataType()).isEqualTo(DataType.DECIMAL);
        assertThat(SourceConverter.normaliseValue("2024-01-31T10:00:00Z", DataType.DATE))
                .isEqualTo("2024-01-31");
        assertThat(SourceConverter.normaliseValue("TRUE", DataType.BOOLEAN)).isEqualTo("true");
        assertThat(SourceConverter.normaliseValue("1e2", DataType.INTEGER)).isEqualTo("100");
        assertThat(SourceConverter.normaliseValue("x", DataType.DATE)).isEqualTo("x");
    }

    @Test
    void otherKinds() {
        assertThat(SourceConverter.key(new Source.TypeSource("acme:invoice"))).isEqualTo("type|acme:invoice|");
        assertThat(SourceConverter.key(new Source.TagSource("signed"))).isEqualTo("tag|signed|");
        assertThat(SourceConverter.key(new Source.CategorySource("HR/Personnel")))
                .isEqualTo("category|HR/Personnel|");
        assertThat(SourceConverter.key(new Source.PropertySource("cm:author", "Lilian")))
                .isEqualTo("property|Lilian|cm:author");
    }
}
