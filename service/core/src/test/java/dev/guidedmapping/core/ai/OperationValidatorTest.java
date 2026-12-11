package dev.guidedmapping.core.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.testing.FakeCheckContext;
import dev.guidedmapping.core.testing.FakeConnector;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OperationValidatorTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private OperationValidator validator;
    private FakeCheckContext context;
    private List<WorkingMapping> current;

    @BeforeEach
    void setUp() {
        validator = new OperationValidator(new SchemaValidator(), MAPPER);
        context = new FakeCheckContext(new FakeConnector(), FixtureSchemas.seed());
        current = MAPPER.readValue(
                json("[{'id':'m-1','targetContentType':'Contract','source':{'type':'folder','path':'"
                        + FixtureSchemas.CONTRACTS + "','includeSubfolders':true},"
                        + "'properties':[{'sourceProperty':'acme:contract','targetProperty':'contentType',"
                        + "'dataType':'string','generated':true}],'acceptedFlags':[],'status':'accepted',"
                        + "'reasonKey':'reason.location','rev':1}]"),
                MAPPER.getTypeFactory().constructCollectionType(List.class, WorkingMapping.class));
    }

    private static String json(String text) {
        return text.replace('\'', '"');
    }

    private List<JsonNode> operations(String text) {
        List<JsonNode> list = new java.util.ArrayList<>();
        MAPPER.readTree(json(text)).forEach(list::add);
        return list;
    }

    private OperationValidator.Result chat(List<JsonNode> operations) {
        return validator.validate(operations, context, current, false, OperationValidator.Mode.CHAT, null, null);
    }

    private static String addInvoices(String properties) {
        return "{'op':'add','mapping':{'id':'new-1','targetContentType':'Invoice','source':{'type':'folder','path':'"
                + FixtureSchemas.INVOICES + "','includeSubfolders':true},'properties':[" + properties + "]}}";
    }

    @Test
    void validOperationsPass() {
        var result = validator.validate(
                operations("["
                        + addInvoices("{'sourceProperty':'acme:vendor','targetProperty':'vendor','dataType':'string'}")
                        + ",{'op':'move','id':'m-1','toIndex':1},{'op':'delete','id':'new-1'}]"),
                context,
                current,
                false,
                OperationValidator.Mode.CHAT,
                null,
                null);
        assertThat(result.invalid()).isEmpty();
        assertThat(result.operations())
                .hasSize(3)
                .first()
                .isInstanceOfSatisfying(
                        Operation.AddOp.class,
                        add -> assertThat(add.mapping().id()).isEqualTo("new-1"));
        assertThat(result.notSure()).isEmpty();
    }

    @Test
    void anUnknownPropertyDropsTheOperation() {
        var result = validator.validate(
                operations(
                        "[" + addInvoices("{'sourceProperty':'acme:nothing','targetProperty':'x','dataType':'string'}")
                                + "]"),
                context,
                current,
                false,
                OperationValidator.Mode.CHAT,
                null,
                null);
        assertThat(result.operations()).isEmpty();
        assertThat(result.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.reference");
        assertThat(result.notSure())
                .extracting(OperationValidator.NotSure::signal)
                .containsExactly("dropped-references");
    }

    @Test
    void anAcceptedFlagInTheOutputIsRejectedByTheSchema() {
        var result = validator.validate(
                operations(
                        "[{'op':'update','id':'m-1','mapping':{'id':'m-1','targetContentType':'Contract',"
                                + "'source':{'type':'folder','path':'" + FixtureSchemas.CONTRACTS
                                + "','includeSubfolders':true},"
                                + "'properties':[],'acceptedFlags':[{'code':'F1','subject':{},'acceptedAt':'2026-01-01T00:00:00Z'}]}}]"),
                context,
                current,
                false,
                OperationValidator.Mode.CHAT,
                null,
                null);
        assertThat(result.operations()).isEmpty();
        assertThat(result.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.schema");
    }

    @Test
    void unknownIdsAndUnknownOperationsButAnyValidTargetName() {
        var result = chat(operations("[{'op':'delete','id':'m-9'},{'op':'accept','id':'m-1'},"
                + addInvoices("").replace("'Invoice'", "'Purchase order'") + "]"));
        assertThat(result.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.unknownId", "ai.invalid.schema");
        assertThat(result.operations()).singleElement().isInstanceOf(Operation.AddOp.class);
    }

    @Test
    void aTargetNameWithoutLetterOrDigitIsRefusedInBothModes() {
        String bad = addInvoices("").replace("'Invoice'", "'!!!'");
        assertThat(chat(operations("[" + bad + "]")).invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.name");
        var suggest = validator.validate(
                operations("[" + bad + "]"),
                context,
                current,
                false,
                OperationValidator.Mode.SUGGEST,
                List.of("!!!"),
                Set.of());
        assertThat(suggest.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.name");
        assertThat(suggest.notSure()).isEmpty();
    }

    @Test
    void suggestKeepsAddsForTheSetWithTheGroupSpelling() {
        String contracts = addInvoices("").replace("'Invoice'", "'invoices'");
        var result = validator.validate(
                operations("[" + contracts + "," + addInvoices("").replace("'Invoice'", "'Staff'") + "]"),
                context,
                current,
                false,
                OperationValidator.Mode.SUGGEST,
                List.of("Invoice"),
                Set.of());
        assertThat(result.operations())
                .singleElement()
                .isInstanceOfSatisfying(
                        Operation.AddOp.class,
                        add -> assertThat(add.mapping().targetContentType()).isEqualTo("Invoice"));
        assertThat(result.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.outsideSet");
        assertThat(result.notSure())
                .extracting(OperationValidator.NotSure::signal)
                .containsExactly("name-only");
    }

    @Test
    void suggestUpdatesOnlyTheCardsOfTheRunAndNeverDeletesOrMoves() {
        String update = "{'op':'update','id':'m-1','mapping':{'id':'m-1','targetContentType':'%s',"
                + "'source':{'type':'folder','path':'" + FixtureSchemas.CONTRACTS + "','includeSubfolders':true},"
                + "'properties':[]}}";
        String ops = "[" + update.formatted("contract") + "," + update.formatted("Invoice")
                + ",{'op':'delete','id':'m-1'},{'op':'move','id':'m-1','toIndex':0}]";
        var inRun = validator.validate(
                operations(ops),
                context,
                current,
                false,
                OperationValidator.Mode.SUGGEST,
                List.of("Contract", "Invoice"),
                Set.of("m-1"));
        assertThat(inRun.operations())
                .singleElement()
                .isInstanceOfSatisfying(
                        Operation.UpdateOp.class,
                        update1 -> assertThat(update1.mapping().targetContentType())
                                .isEqualTo("Contract"));
        assertThat(inRun.invalid())
                .extracting(OperationValidator.Invalid::textKey)
                .containsExactly("ai.invalid.outsideSet", "ai.invalid.outsideSet", "ai.invalid.outsideSet");
        var notInRun = validator.validate(
                operations("[" + update.formatted("Contract") + "]"),
                context,
                current,
                false,
                OperationValidator.Mode.SUGGEST,
                List.of("Contract"),
                null);
        assertThat(notInRun.operations()).isEmpty();
    }

    @Test
    void notSureSignals() {
        var result = validator.validate(
                operations("[" + addInvoices("") + "]"),
                context,
                current,
                true,
                OperationValidator.Mode.CHAT,
                null,
                null);
        assertThat(result.operations()).hasSize(1);
        assertThat(result.notSure())
                .extracting(OperationValidator.NotSure::signal)
                .containsExactly("name-only", "trimmed-schema");
        assertThat(result.notSure().get(0).mappingId()).isEqualTo("new-1");
    }
}
