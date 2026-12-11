package dev.guidedmapping.core.suggest;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.ReviewStatus;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetTypes;
import dev.guidedmapping.core.targets.TargetTypesLoader;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.io.FileInputStream;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RuleSuggesterTest {

    private List<WorkingMapping> suggestions;

    @BeforeEach
    void suggest() throws Exception {
        TargetTypes targets;
        try (var input = new FileInputStream("../../config/targets.yml")) {
            targets = TargetTypesLoader.load(input, "targets.yml");
        }
        suggestions = new RuleSuggester().suggest(FixtureSchemas.seed(), targets);
    }

    @Test
    void threeSuggestionsForTheSeedSchema() {
        assertThat(suggestions)
                .extracting(WorkingMapping::targetContentType)
                .containsExactly("Contract", "Invoice", "HR document");
        assertThat(suggestions.get(0).source()).isEqualTo(new Source.LocationSource(FixtureSchemas.CONTRACTS, true));
        assertThat(suggestions.get(1).source()).isEqualTo(new Source.LocationSource(FixtureSchemas.INVOICES, true));
        assertThat(suggestions.get(2).source()).isEqualTo(new Source.CategorySource("HR/Personnel"));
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
    void propertyRowsOfTheContractSuggestion() {
        List<PropertyRow> contract = suggestions.get(0).toMapping().userRows();
        assertThat(contract)
                .extracting(PropertyRow::targetProperty)
                .containsExactly("createdDate", "contractType", "counterparty", "effectiveDate", "status", "country");
        assertThat(contract.get(0).sourceProperty()).isEqualTo("cm:created");
        assertThat(contract.get(0).format()).isEqualTo(RuleSuggester.DATETIME_FORMAT);
        List<PropertyRow> invoice = suggestions.get(1).toMapping().userRows();
        assertThat(invoice)
                .extracting(PropertyRow::targetProperty)
                .containsExactly("createdDate", "vendor", "amount", "invoiceDate", "country");
        assertThat(suggestions.get(0).properties().get(0).sourceProperty()).isEqualTo("acme:contract");
        assertThat(suggestions.get(2).properties().get(0).sourceProperty()).isEqualTo("HR document");
    }
}
