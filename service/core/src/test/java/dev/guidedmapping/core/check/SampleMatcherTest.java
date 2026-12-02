package dev.guidedmapping.core.check;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SampleMatcherTest {

    private final SampleMatcher matcher = new SampleMatcher(new SchemaIndex(FixtureSchemas.seed()));

    private static SampleItem item(
            String path, String type, List<String> tags, List<String> categories, Map<String, Object> props) {
        return new SampleItem("n", "doc.txt", path, type, List.of(), tags, categories, props, 1);
    }

    @Test
    void locationMatchesByPrefixWithASegmentBoundary() {
        SampleItem inSub =
                item(FixtureSchemas.CONTRACTS + "/2024/doc.txt", "cm:content", List.of(), List.of(), Map.of());
        assertThat(matcher.predicate(new Source.LocationSource(FixtureSchemas.CONTRACTS, true), Set.of(), null)
                        .test(inSub))
                .isTrue();
        assertThat(matcher.predicate(
                                new Source.LocationSource("/Sites/legal/documentLibrary/Contract", true),
                                Set.of(),
                                null)
                        .test(inSub))
                .isFalse();
    }

    @Test
    void typeMatchesSubtypes() {
        SampleItem contract = item("/x/doc.txt", "acme:contract", List.of(), List.of(), Map.of());
        assertThat(matcher.predicate(new Source.TypeSource("acme:contract"), Set.of(), null)
                        .test(contract))
                .isTrue();
        assertThat(matcher.predicate(new Source.TypeSource("cm:content"), Set.of(), null)
                        .test(contract))
                .isTrue();
        assertThat(matcher.predicate(new Source.TypeSource("acme:invoice"), Set.of(), null)
                        .test(contract))
                .isFalse();
    }

    @Test
    void tagIsCaseInsensitiveAndCategoryUsesTheSubtree() {
        SampleItem tagged = item("/x/doc.txt", "cm:content", List.of("Signed"), List.of("cat-sub"), Map.of());
        assertThat(matcher.predicate(new Source.TagSource("signed"), Set.of(), null)
                        .test(tagged))
                .isTrue();
        assertThat(matcher.predicate(new Source.CategorySource("HR"), Set.of("cat-hr", "cat-sub"), null)
                        .test(tagged))
                .isTrue();
        assertThat(matcher.predicate(new Source.CategorySource("HR"), Set.of("cat-hr"), null)
                        .test(tagged))
                .isFalse();
    }

    @Test
    void propertyValuesByDataType() {
        assertThat(SampleMatcher.valueEquals(" Lilian ", "lilian", DataType.STRING))
                .isTrue();
        assertThat(SampleMatcher.valueEquals("2024-01-31T00:00:00.000+0000", "2024-01-31", DataType.DATE))
                .isTrue();
        assertThat(SampleMatcher.valueEquals(1.0, "1", DataType.DECIMAL)).isTrue();
        assertThat(SampleMatcher.valueEquals("True", "true", DataType.BOOLEAN)).isTrue();
        assertThat(SampleMatcher.valueEquals("2024-01-31T10:00:00Z", "2024-01-31T11:00:00+01:00", DataType.DATETIME))
                .isTrue();
        assertThat(SampleMatcher.valueEquals(List.of("a", "b"), "B", DataType.STRING))
                .isTrue();
        assertThat(SampleMatcher.valueEquals(null, "x", DataType.STRING)).isFalse();
        assertThat(SampleMatcher.valueEquals("abc", "1", DataType.INTEGER)).isFalse();
    }

    @Test
    void hasValue() {
        SampleItem item =
                item("/x/doc.txt", "cm:content", List.of(), List.of(), Map.of("a", "x", "b", " ", "c", List.of()));
        assertThat(SampleMatcher.hasValue(item, "a")).isTrue();
        assertThat(SampleMatcher.hasValue(item, "b")).isFalse();
        assertThat(SampleMatcher.hasValue(item, "c")).isFalse();
        assertThat(SampleMatcher.hasValue(item, "d")).isFalse();
    }
}
