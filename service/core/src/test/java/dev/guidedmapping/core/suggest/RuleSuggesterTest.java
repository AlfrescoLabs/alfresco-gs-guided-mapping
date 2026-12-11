package dev.guidedmapping.core.suggest;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.groups.RuleGroups;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.ReviewStatus;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RuleSuggesterTest {

    private static final List<String> ROOTS = List.of("Regions", "Languages", "Software Document Classification");

    private List<Group> groups;
    private List<WorkingMapping> suggestions;

    /** The set of the main flow: Contract and Invoice, and the HR group renamed to "HR document". */
    @BeforeEach
    void suggest() {
        groups = new RuleGroups().build(FixtureSchemas.seed(), ROOTS);
        List<Group> set =
                List.of(named("Contract"), named("Invoice"), named("HR").withName("HR document"));
        suggestions = new RuleSuggester().suggest(FixtureSchemas.seed(), set, "cm:created");
    }

    private Group named(String name) {
        return groups.stream()
                .filter(group -> group.name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void oneSuggestionPerGroupOfTheSet() {
        assertThat(suggestions)
                .extracting(WorkingMapping::targetContentType)
                .containsExactly("Contract", "Invoice", "HR document");
        assertThat(suggestions.get(0).source()).isEqualTo(new Source.LocationSource(FixtureSchemas.CONTRACTS, true));
        assertThat(suggestions.get(1).source()).isEqualTo(new Source.LocationSource(FixtureSchemas.INVOICES, true));
        assertThat(suggestions.get(2).source()).isEqualTo(new Source.CategorySource("HR"));
        assertThat(suggestions).extracting(WorkingMapping::id).containsExactly("new-1", "new-2", "new-3");
        assertThat(suggestions)
                .allSatisfy(mapping -> assertThat(mapping.status()).isEqualTo(ReviewStatus.SUGGESTED));
    }

    @Test
    void reasonsNameTheSource() {
        assertThat(suggestions.get(0).reasonKey()).isEqualTo("reason.location");
        assertThat(suggestions.get(0).reasonParams())
                .containsEntry("source", "legal / Contracts")
                .containsEntry("target", "Contract");
        assertThat(suggestions.get(2).reasonKey()).isEqualTo("reason.category");
    }

    @Test
    void propertyRowsComeFromTheRepositoryTypeAndItsAspects() {
        List<PropertyRow> contract = suggestions.get(0).toMapping().userRows();
        assertThat(contract)
                .extracting(PropertyRow::targetProperty)
                .containsExactly("createdDate", "contractType", "counterparty", "effectiveDate", "status", "country");
        assertThat(contract.get(0).sourceProperty()).isEqualTo("cm:created");
        assertThat(contract.get(0).format()).isEqualTo(RuleSuggester.DATETIME_FORMAT);
        assertThat(contract.get(3).format()).isEqualTo(RuleSuggester.DATE_FORMAT);
        List<PropertyRow> invoice = suggestions.get(1).toMapping().userRows();
        assertThat(invoice)
                .extracting(PropertyRow::targetProperty)
                .containsExactly("createdDate", "vendor", "amount", "invoiceDate", "country");
        assertThat(suggestions.get(0).properties().get(0).sourceProperty()).isEqualTo("acme:contract");
        assertThat(suggestions.get(2).properties().get(0).sourceProperty()).isEqualTo("HR document");
    }

    @Test
    void withoutARepositoryTypeOnlyTheCreatedDate() {
        assertThat(suggestions.get(2).toMapping().userRows())
                .extracting(PropertyRow::targetProperty)
                .containsExactly("createdDate");
    }

    @Test
    void aGroupWithoutSourcesGetsNoCard() {
        Group typed =
                new Group("Typed", dev.guidedmapping.core.model.GroupOrigin.USER, true, List.of(), null, null, false);
        assertThat(new RuleSuggester().suggest(FixtureSchemas.seed(), List.of(typed), "cm:created"))
                .isEmpty();
    }

    @Test
    void theTypeSourceComesAfterTheLocation() {
        Group typeOnly = Group.rules("Contract", List.of(new Source.TypeSource("acme:contract")), "acme:contract");
        WorkingMapping mapping = new RuleSuggester()
                .suggest(FixtureSchemas.seed(), List.of(typeOnly), "cm:created")
                .get(0);
        assertThat(mapping.source()).isEqualTo(new Source.TypeSource("acme:contract"));
        assertThat(mapping.reasonKey()).isEqualTo("reason.type");
    }
}
