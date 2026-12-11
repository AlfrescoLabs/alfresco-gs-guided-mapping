package dev.guidedmapping.core.groups;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupOrigin;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleGroupsTest {

    private static final List<String> ROOTS = List.of("Regions", "Languages", "Software Document Classification");

    private final RuleGroups rules = new RuleGroups();

    @Test
    void theSeedSchemaGivesTheGroupsOfTheTestData() {
        List<Group> groups = rules.build(FixtureSchemas.seed(), ROOTS);
        assertThat(groups)
                .extracting(Group::name)
                .containsExactly("Contract", "Invoice", "Staff", "HR", "signed", "urgent");
        assertThat(groups.get(0).sources())
                .containsExactly(
                        new Source.TypeSource("acme:contract"),
                        new Source.LocationSource(FixtureSchemas.CONTRACTS, true));
        assertThat(groups.get(0).repositoryType()).isEqualTo("acme:contract");
        assertThat(groups.get(1).sources())
                .containsExactly(
                        new Source.TypeSource("acme:invoice"),
                        new Source.LocationSource(FixtureSchemas.INVOICES, true));
        assertThat(groups.get(3).sources()).containsExactly(new Source.CategorySource("HR"));
        assertThat(groups.get(3).repositoryType()).isNull();
        assertThat(groups).allSatisfy(group -> {
            assertThat(group.origin()).isEqualTo(GroupOrigin.RULES);
            assertThat(group.ticked()).isFalse();
            assertThat(group.suggestionsDone()).isFalse();
        });
    }

    @Test
    void folderTypesAndDefaultCategoryRootsGiveNoGroup() {
        RepositorySchema seed = FixtureSchemas.seed();
        List<TypeItem> types = new ArrayList<>(seed.types());
        types.add(new TypeItem("acme:project", "Project", "cm:folder", List.of(), List.of(), false));
        List<dev.guidedmapping.connector.api.model.CategoryItem> categories = new ArrayList<>(seed.categories());
        categories.add(new dev.guidedmapping.connector.api.model.CategoryItem("regions", "Regions", null));
        RepositorySchema schema = new RepositorySchema(
                seed.locations(), types, seed.aspects(), seed.properties(), seed.tags(), categories, List.of(), false);
        assertThat(rules.build(schema, ROOTS)).extracting(Group::name).doesNotContain("Project", "Regions");
    }

    @Test
    void namesAreCleanedAndInvalidNamesDropped() {
        RepositorySchema schema = schema(List.of(new TagItem("t1", "-"), new TagItem("t2", "x".repeat(150))));
        List<Group> groups = rules.build(schema, ROOTS);
        assertThat(groups)
                .singleElement()
                .satisfies(group -> assertThat(group.name()).hasSize(100));
    }

    @Test
    void aTypeWithoutTitleIsNamedAfterItsLocalPart() {
        RepositorySchema seed = FixtureSchemas.seed();
        TypeItem untitled = new TypeItem("acme:memo", "acme:memo", "cm:content", List.of(), List.of(), true);
        RepositorySchema schema = new RepositorySchema(
                List.of(), List.of(untitled), List.of(), seed.properties(), List.of(), List.of(), List.of(), false);
        assertThat(rules.build(schema, ROOTS)).extracting(Group::name).containsExactly("memo");
    }

    @Test
    void onlyLocationsOneLevelBelowTheirRootAndMergedLabelsKeepTheFirstName() {
        List<LocationItem> locations = List.of(
                new LocationItem("n1", "/Projects/Alpha/Plans", "Projects / Alpha / Plans", 1),
                new LocationItem("n2", "/Projects/Alpha/Plans/2025", "Projects / Alpha / Plans / 2025", 2));
        RepositorySchema schema = new RepositorySchema(
                locations,
                List.of(),
                List.of(),
                List.of(),
                List.of(new TagItem("t1", "plans")),
                List.of(),
                List.of(),
                false);
        List<Group> groups = rules.build(schema, ROOTS);
        assertThat(groups).singleElement().satisfies(group -> {
            assertThat(group.name()).isEqualTo("Plans");
            assertThat(group.sources()).hasSize(2);
        });
    }

    private static RepositorySchema schema(List<TagItem> tags) {
        return new RepositorySchema(List.of(), List.of(), List.of(), List.of(), tags, List.of(), List.of(), false);
    }
}
