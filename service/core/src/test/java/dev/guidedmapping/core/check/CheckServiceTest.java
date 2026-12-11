package dev.guidedmapping.core.check;

import static dev.guidedmapping.core.testing.States.CONTRACTS;
import static dev.guidedmapping.core.testing.States.INVOICES;
import static dev.guidedmapping.core.testing.States.LILIAN;
import static dev.guidedmapping.core.testing.States.PERSONNEL;
import static dev.guidedmapping.core.testing.States.SEED_GROUPS;
import static dev.guidedmapping.core.testing.States.mapping;
import static dev.guidedmapping.core.testing.States.row;
import static dev.guidedmapping.core.testing.States.state;
import static dev.guidedmapping.core.testing.States.stateWithGroups;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.core.check.result.CheckResult;
import dev.guidedmapping.core.check.result.Flag;
import dev.guidedmapping.core.check.result.MappingCheck;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.testing.FakeCheckContext;
import dev.guidedmapping.core.testing.FakeConnector;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class CheckServiceTest {

    private static final String CONTRACT_ROWS = row("cm:created", "createdDate", "datetime")
            + row("acme:contractType", "contractType", "string")
            + row("acme:counterparty", "counterparty", "string")
            + row("acme:effectiveDate", "effectiveDate", "date")
            + row("acme:status", "status", "string")
            + row("acme:country", "country", "string");
    private static final String INVOICE_ROWS = row("cm:created", "createdDate", "datetime")
            + row("acme:vendor", "vendor", "string")
            + row("acme:amount", "amount", "decimal")
            + row("acme:invoiceDate", "invoiceDate", "date")
            + row("acme:country", "country", "string");

    private FakeConnector connector;
    private FakeCheckContext context;
    private CheckService service;

    @BeforeEach
    void setUp() {
        connector = new FakeConnector()
                .count("location|/Sites/legal/documentLibrary/Contracts|", new CountResult.Exact(30))
                .count("location|/Sites/finance/documentLibrary/Invoices|", new CountResult.Exact(21))
                .count("category|HR/Personnel|", new CountResult.Exact(10));
        context = new FakeCheckContext(connector, FixtureSchemas.seed());
        service = new CheckService(new SchemaValidator(), new FlagEngine(0.10, 5), new SplittableRandom(1), 100, true);
    }

    private CheckResult check(CheckService.Mode mode, JsonNode state) {
        return service.check(new CheckService.Request(7, mode, null, List.of(), state), context);
    }

    private static List<String> codes(MappingCheck check) {
        return check.flags().stream().map(Flag::code).toList();
    }

    @Test
    void invoiceToContractGivesThreeOtherTypeFlagsAndNoItems() {
        CheckResult result = check(
                CheckService.Mode.EXPORT,
                stateWithGroups(
                        SEED_GROUPS,
                        mapping("m-1", "Contract", CONTRACTS, "accepted", CONTRACT_ROWS, ""),
                        mapping("m-2", "Contract", LILIAN, "accepted", INVOICE_ROWS, ""),
                        mapping(
                                "m-3",
                                "HR document",
                                PERSONNEL,
                                "accepted",
                                row("cm:created", "createdDate", "datetime"),
                                "")));

        assertThat(result.revision()).isEqualTo(7);
        assertThat(result.sampleSize()).isEqualTo(60);
        assertThat(codes(result.mappings().get(0))).isEmpty();
        assertThat(result.mappings().get(0).count().index()).isEqualTo(30);
        MappingCheck lilian = result.mappings().get(1);
        assertThat(codes(lilian)).containsExactlyInAnyOrder("F1", "F2", "F2", "F2");
        assertThat(lilian.flags())
                .filteredOn(flag -> flag.code().equals("F2"))
                .extracting(flag -> flag.params().get("property"))
                .containsExactlyInAnyOrder("Vendor", "Amount", "Invoice date");
        assertThat(lilian.flags())
                .filteredOn(flag -> flag.code().equals("F2"))
                .allSatisfy(flag -> assertThat(flag.params())
                        .containsEntry("owner", "Invoice")
                        .containsEntry("target", "Contract"));
        assertThat(lilian.flags())
                .filteredOn(flag -> flag.code().equals("F1"))
                .singleElement()
                .satisfies(flag -> assertThat(flag.variant()).isEqualTo("estimate"));
        assertThat(lilian.count().estimate()).isZero();
        assertThat(codes(result.mappings().get(2))).isEmpty();
        assertThat(result.mappings().get(2).count().index()).isEqualTo(10);
        assertThat(result.openFlags()).isEqualTo(4);
        assertThat(result.notes()).contains("note.secondaryChildren", "note.sampling");
        assertThat(lilian.descriptionParams()).containsEntry("source", "Author = Lilian");
    }

    @Test
    void reviewModeMakesNoCountOrSampleCall() {
        CheckResult result = check(
                CheckService.Mode.REVIEW, state(mapping("m-1", "Contract", CONTRACTS, "suggested", CONTRACT_ROWS, "")));
        assertThat(connector.calls("countExact")).isZero();
        assertThat(connector.calls("sample")).isZero();
        assertThat(result.sampleId()).isNull();
        assertThat(codes(result.mappings().get(0))).containsExactly("F0");
        assertThat(result.mappings().get(0).flags().get(0).actions()).containsExactly("accept");
    }

    @Test
    void offsetSampleGivesTheNoteWithItsLimit() {
        Sample seed = FixtureSchemas.seedSample();
        context.replaceSample(new Sample("offset-sample", seed.total(), Sample.Method.OFFSET, seed.items(), false));
        CheckResult result = check(
                CheckService.Mode.EXPORT, state(mapping("m-1", "Contract", CONTRACTS, "accepted", CONTRACT_ROWS, "")));
        assertThat(result.notes()).contains("note.offsetLimit");
        assertThat(result.offsetLimit()).isEqualTo(context.settings().sampleOffsetLimit());
        CheckResult dbid = check(
                CheckService.Mode.REVIEW, state(mapping("m-1", "Contract", CONTRACTS, "accepted", CONTRACT_ROWS, "")));
        assertThat(dbid.offsetLimit()).isNull();
    }

    @Test
    void cachedCountsMakeNoSecondConnectorCall() {
        JsonNode state = state(mapping("m-1", "Contract", CONTRACTS, "accepted", CONTRACT_ROWS, ""));
        check(CheckService.Mode.EXPORT, state);
        check(CheckService.Mode.EXPORT, state);
        assertThat(connector.calls("countExact")).isEqualTo(1);
        assertThat(connector.calls("sample")).isEqualTo(1);
    }

    @Test
    void acceptedFlagStaysAccepted() {
        String accepted = "{'code':'F1','subject':{'source':" + LILIAN + "},'acceptedAt':'2026-12-02T10:00:00Z'}";
        CheckResult result =
                check(CheckService.Mode.EXPORT, state(mapping("m-1", "Contract", LILIAN, "accepted", "", accepted)));
        assertThat(result.mappings().get(0).flags())
                .singleElement()
                .satisfies(flag -> assertThat(flag.accepted()).isTrue());
        assertThat(result.mappings().get(0).status()).isEqualTo("ready");
        assertThat(result.openFlags()).isZero();
    }

    @Test
    void differentBaselineResetsSampleBasedAcceptedFlags() {
        String accepted = "{'code':'F1','subject':{'source':" + LILIAN + "},'acceptedAt':'2026-12-02T10:00:00Z'}";
        JsonNode state = state(mapping("m-1", "Contract", LILIAN, "accepted", "", accepted));
        CheckResult first = service.check(
                new CheckService.Request(1, CheckService.Mode.EXPORT, "old-sample", List.of(), state), context);
        assertThat(first.resetAcceptedFlags())
                .singleElement()
                .satisfies(reset -> assertThat(reset.code()).isEqualTo("F1"));
        assertThat(first.openFlags()).isEqualTo(1);
        CheckResult again = service.check(
                new CheckService.Request(2, CheckService.Mode.EXPORT, "old-sample", List.of(), state), context);
        assertThat(again.resetAcceptedFlags()).hasSize(1);
        CheckResult matching = service.check(
                new CheckService.Request(3, CheckService.Mode.EXPORT, first.sampleId(), List.of(), state), context);
        assertThat(matching.resetAcceptedFlags()).isEmpty();
        assertThat(matching.openFlags()).isZero();
    }

    @Test
    void earlierSourceGivesMissingSourceElseUnknownReference() {
        String gone =
                "{'signal':'location','type':'folder','path':'/Sites/legal/documentLibrary/Old','includeSubfolders':true}";
        CheckResult unknown =
                check(CheckService.Mode.REVIEW, state(mapping("m-1", "Contract", gone, "accepted", "", "")));
        assertThat(codes(unknown.mappings().get(0))).containsExactly("F7");
        context.earlier().add("location|/Sites/legal/documentLibrary/Old|");
        CheckResult missing =
                check(CheckService.Mode.REVIEW, state(mapping("m-1", "Contract", gone, "accepted", "", "")));
        assertThat(codes(missing.mappings().get(0))).containsExactly("F4");
        assertThat(missing.mappings().get(0).flags().get(0).acceptable()).isFalse();
    }

    @Test
    void lookupResolvesASourceBeyondTheCapOnce() {
        String deep =
                "{'signal':'location','type':'folder','path':'/Sites/legal/documentLibrary/Contracts/2024/Q1/Signed','includeSubfolders':true}";
        connector.lookup(
                LookupKind.LOCATION,
                "/Sites/legal/documentLibrary/Contracts/2024/Q1/Signed",
                new LocationItem(
                        "node-signed",
                        "/Sites/legal/documentLibrary/Contracts/2024/Q1/Signed",
                        "legal / Contracts / 2024 / Q1 / Signed",
                        4));
        JsonNode state = state(mapping("m-1", "Contract", deep, "accepted", "", ""));
        assertThat(codes(check(CheckService.Mode.REVIEW, state).mappings().get(0)))
                .isEmpty();
        check(CheckService.Mode.REVIEW, state);
        assertThat(connector.calls("lookup")).isEqualTo(1);
    }

    @Test
    void duplicateIdsAndTargetPropertiesAreFlagged() {
        String rows = row("cm:created", "createdDate", "datetime") + row("cm:modified", "createdDate", "datetime");
        CheckResult result = check(
                CheckService.Mode.REVIEW,
                state(
                        mapping("m-1", "Contract", CONTRACTS, "accepted", rows, ""),
                        mapping("m-1", "Invoice", INVOICES, "accepted", "", "")));
        assertThat(codes(result.mappings().get(0))).containsExactlyInAnyOrder("F7", "F5");
        assertThat(codes(result.mappings().get(1))).containsExactly("F7");
        assertThat(result.mappings().get(1).flags().get(0).actions()).containsExactly("new-id", "delete-mapping");
    }

    @Test
    void unknownPropertyIsFlaggedButATypedTargetIsNot() {
        CheckResult result = check(
                CheckService.Mode.REVIEW,
                state(mapping("m-1", "Memo", CONTRACTS, "accepted", row("acme:missing", "missing", "string"), "")));
        assertThat(result.mappings().get(0).flags())
                .extracting(flag -> flag.target().kind())
                .containsExactly("property");
    }

    @Test
    void otherTypeUsesTheTypeSourceBeforeTheGroup() {
        String invoiceType = "{'signal':'type','type':'contentType','contentType':'acme:invoice'}";
        CheckResult result = check(
                CheckService.Mode.EXPORT,
                stateWithGroups(SEED_GROUPS, mapping("m-1", "Contract", invoiceType, "accepted", INVOICE_ROWS, "")));
        assertThat(codes(result.mappings().get(0))).doesNotContain("F2");
    }

    @Test
    void noOtherTypeFlagWithoutARepositoryType() {
        CheckResult result = check(
                CheckService.Mode.EXPORT, state(mapping("m-1", "Contract", LILIAN, "accepted", INVOICE_ROWS, "")));
        assertThat(codes(result.mappings().get(0))).doesNotContain("F2");
    }

    @Test
    void overlapIsFlaggedOnBothMappingsWithContainment() {
        String legal =
                "{'signal':'location','type':'folder','path':'/Sites/legal/documentLibrary','includeSubfolders':true}";
        connector.lookup(
                LookupKind.LOCATION,
                "/Sites/legal/documentLibrary",
                new LocationItem("node-legal", "/Sites/legal/documentLibrary", "legal", 0));
        CheckResult result = check(
                CheckService.Mode.EXPORT,
                state(
                        mapping("m-1", "Contract", legal, "accepted", "", ""),
                        mapping("m-2", "Invoice", CONTRACTS, "accepted", "", "")));
        Flag earlier = result.mappings().get(0).flags().stream()
                .filter(flag -> flag.code().equals("F6"))
                .findFirst()
                .orElseThrow();
        Flag later = result.mappings().get(1).flags().stream()
                .filter(flag -> flag.code().equals("F6"))
                .findFirst()
                .orElseThrow();
        assertThat(earlier.variant()).isEqualTo("overlap");
        assertThat(later.variant()).isEqualTo("contained");
        assertThat(later.params()).containsEntry("otherIndex", "1");
    }

    @Test
    void rarelySetPropertyIsFlagged() {
        CheckResult result = check(
                CheckService.Mode.EXPORT,
                state(mapping("m-1", "Contract", CONTRACTS, "accepted", row("cm:title", "title", "string"), "")));
        assertThat(result.mappings().get(0).flags()).singleElement().satisfies(flag -> {
            assertThat(flag.code()).isEqualTo("F3");
            assertThat(flag.params()).containsEntry("percent", "0");
        });
    }

    @Test
    void unavailableCountUsesTheEstimate() {
        connector.count(
                "location|/Sites/legal/documentLibrary/Contracts|", new CountResult.Unavailable(ErrorCode.TIMEOUT));
        CheckResult result =
                check(CheckService.Mode.EXPORT, state(mapping("m-1", "Contract", CONTRACTS, "accepted", "", "")));
        assertThat(result.mappings().get(0).count().unavailable()).isTrue();
        assertThat(result.mappings().get(0).count().estimate()).isEqualTo(30);
    }

    @Test
    void invalidStateIsRejected() {
        JsonNode bad = state("{'id':'m-1'}");
        assertThatThrownBy(() -> check(CheckService.Mode.REVIEW, bad))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_STATE));
    }

    @Test
    void rowZeroIsRegeneratedFromTheGroup() {
        var validated = service.validated(
                stateWithGroups(SEED_GROUPS, mapping("m-1", "Invoice", INVOICES, "accepted", "", "")),
                FixtureSchemas.seed());
        assertThat(validated.mappings().get(0).properties().get(0).sourceProperty())
                .isEqualTo("acme:invoice");
        assertThat(validated.groups()).hasSize(3);
    }

    @Test
    void rowZeroIsAlwaysThereForATypedTarget() {
        var validated =
                service.validated(state(mapping("m-1", "Memo", INVOICES, "accepted", "", "")), FixtureSchemas.seed());
        assertThat(validated.mappings().get(0).properties().get(0).sourceProperty())
                .isEqualTo("Memo");
    }
}
