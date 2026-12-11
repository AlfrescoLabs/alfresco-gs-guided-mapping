package dev.guidedmapping.core.model;

import static dev.guidedmapping.core.model.Fixtures.LOCATION;
import static dev.guidedmapping.core.model.Fixtures.file;
import static dev.guidedmapping.core.model.Fixtures.json;
import static dev.guidedmapping.core.model.Fixtures.mapping;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SchemaValidatorTest {

    private final SchemaValidator validator = new SchemaValidator();

    @ParameterizedTest
    @ValueSource(
            strings = {
                LOCATION,
                "{'signal':'type','type':'contentType','contentType':'acme:invoice'}",
                "{'signal':'label','type':'tag','tag':'personnel'}",
                "{'signal':'label','type':'category','path':'HR/Personnel'}",
                "{'signal':'property','type':'property','property':'cm:author','value':'Lilian'}"
            })
    void eachSourceShapeIsValid(String source) {
        assertThat(validator.validateExport(json(file(mapping(source, "", "")))))
                .isEmpty();
    }

    @Test
    void unknownFieldIsRejected() {
        String source = "{'signal':'type','type':'contentType','contentType':'acme:invoice','extra':1}";
        assertThat(validator.validateExport(json(file(mapping(source, "", "")))))
                .isNotEmpty();
    }

    @Test
    void includeSubfoldersFalseIsRejected() {
        String source = LOCATION.replace("true", "false");
        assertThat(validator.validateExport(json(file(mapping(source, "", "")))))
                .isNotEmpty();
    }

    @Test
    void rowZeroWithoutGeneratedIsRejected() {
        String text = file(mapping(LOCATION, "", "")).replace(",'generated':true", "");
        assertThat(validator.validateExport(json(text))).isNotEmpty();
    }

    @Test
    void generatedIsNotAllowedAfterRowZero() {
        String row =
                ",{'sourceProperty':'cm:created','targetProperty':'createdDate','dataType':'datetime','generated':true}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, row, "")))))
                .isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"F0", "F4", "F5", "F7"})
    void flagsThatCannotBeAcceptedAreRejected(String code) {
        String flag = "{'code':'" + code + "','subject':{'property':'cm:created'},'acceptedAt':'2026-12-01T09:58:00Z'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, "", flag)))))
                .isNotEmpty();
    }

    @Test
    void acceptedFlagWithMatchingSubjectIsValid() {
        String flag = "{'code':'F2','subject':{'property':'acme:vendor'},'acceptedAt':'2026-12-01T09:58:00Z'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, "", flag)))))
                .isEmpty();
    }

    @Test
    void acceptedFlagWithWrongSubjectIsRejected() {
        String flag = "{'code':'F1','subject':{'property':'acme:vendor'},'acceptedAt':'2026-12-01T09:58:00Z'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, "", flag)))))
                .isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"string", "integer", "decimal", "boolean", "date", "datetime"})
    void eachDataTypeIsValid(String dataType) {
        String row = ",{'sourceProperty':'cm:created','targetProperty':'createdDate','dataType':'" + dataType + "'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, row, "")))))
                .isEmpty();
    }

    @Test
    void unknownDataTypeIsRejected() {
        String row = ",{'sourceProperty':'cm:created','targetProperty':'createdDate','dataType':'money'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, row, "")))))
                .isNotEmpty();
    }

    @Test
    void missingAcceptedAtIsRejected() {
        String flag = "{'code':'F2','subject':{'property':'acme:vendor'}}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, "", flag)))))
                .isNotEmpty();
    }

    @Test
    void exportIdMustStartWithM() {
        String text = file(mapping(LOCATION, "", "")).replace("'m-1'", "'new-1'");
        assertThat(validator.validateExport(json(text))).isNotEmpty();
    }

    @Test
    void workingStateAcceptsWorkingFields() {
        String working = mapping(LOCATION, "", "")
                .replace(
                        "'acceptedFlags':[]",
                        "'acceptedFlags':[],'status':'suggested','reasonKey':'reason.location','reasonParams':{'source':'legal / Contracts'},'editedBy':null,'rev':3");
        assertThat(validator.validateWorking(json(file(working)))).isEmpty();
    }

    @Test
    void workingStateNeedsStatus() {
        String working =
                mapping(LOCATION, "", "").replace("'acceptedFlags':[]", "'acceptedFlags':[],'reasonKey':'x','rev':1");
        assertThat(validator.validateWorking(json(file(working)))).isNotEmpty();
    }

    @Test
    void workingStateRejectsUnknownMappingField() {
        String working = mapping(LOCATION, "", "")
                .replace(
                        "'acceptedFlags':[]",
                        "'acceptedFlags':[],'status':'accepted','reasonKey':'x','rev':1,'localKey':'k'");
        assertThat(validator.validateWorking(json(file(working)))).isNotEmpty();
    }

    @Test
    void exportRejectsWorkingFields() {
        String working =
                mapping(LOCATION, "", "").replace("'acceptedFlags':[]", "'acceptedFlags':[],'status':'accepted'");
        assertThat(validator.validateExport(json(file(working)))).isNotEmpty();
    }

    @Test
    void aiMappingAllowsNewIdsWithoutRowZero() {
        String ai =
                "{'id':'new-1','targetContentType':'Invoice','source':{'signal':'type','type':'contentType','contentType':'acme:invoice'},"
                        + "'properties':[{'sourceProperty':'acme:vendor','targetProperty':'vendor','dataType':'string'}]}";
        assertThat(validator.validateAiMapping(json(ai))).isEmpty();
    }

    @Test
    void aiMappingRejectsAcceptedFlags() {
        String ai =
                "{'id':'new-1','targetContentType':'Invoice','source':{'signal':'type','type':'contentType','contentType':'acme:invoice'},"
                        + "'properties':[],'acceptedFlags':[]}";
        assertThat(validator.validateAiMapping(json(ai))).isNotEmpty();
    }

    @Test
    void errorsCarryAPointer() {
        String row = ",{'sourceProperty':'cm:created','targetProperty':'createdDate','dataType':'money'}";
        assertThat(validator.validateExport(json(file(mapping(LOCATION, row, "")))))
                .anySatisfy(error -> assertThat(error.pointer()).contains("properties"));
    }

    @ParameterizedTest
    @ValueSource(strings = {" Contract", "Contract ", ""})
    void targetNamesAreTrimmedAndNotEmpty(String name) {
        String text = file(mapping(LOCATION, "", "")).replace("'Contract'", "'" + name + "'");
        assertThat(validator.validateExport(json(text))).isNotEmpty();
    }

    @Test
    void targetNamesHaveAtMostOneHundredCharacters() {
        String text = file(mapping(LOCATION, "", "")).replace("'Contract'", "'" + "a".repeat(101) + "'");
        assertThat(validator.validateExport(json(text))).isNotEmpty();
        String ok = file(mapping(LOCATION, "", "")).replace("'Contract'", "'" + "a".repeat(100) + "'");
        assertThat(validator.validateExport(json(ok))).isEmpty();
    }

    private static final String GROUP = "{'name':'Contract','origin':'rules','ticked':false,'sources':[" + LOCATION
            + "]," + "'repositoryType':'acme:contract','suggestionsDone':false}";

    @Test
    void groupsAreValid() {
        assertThat(validator.validateGroups(json("[" + GROUP + "]"))).isEmpty();
    }

    @Test
    void groupsRefuseUnknownFieldsOriginsAndPropertySources() {
        assertThat(validator.validateGroups(json("[" + GROUP.replace("'ticked'", "'extra':1,'ticked'") + "]")))
                .isNotEmpty();
        assertThat(validator.validateGroups(json("[" + GROUP.replace("'rules'", "'robot'") + "]")))
                .isNotEmpty();
        String property = "{'signal':'property','type':'property','property':'cm:author','value':'Lilian'}";
        assertThat(validator.validateGroups(json("[" + GROUP.replace(LOCATION, property) + "]")))
                .isNotEmpty();
    }

    @Test
    void aWorkingStateMayCarryGroups() {
        String state = "{'formatVersion':1,'mappings':[],'groups':[" + GROUP + "]}";
        assertThat(validator.validateWorking(json(state))).isEmpty();
    }

    @Test
    void aiGroupsNeedAReasonAndAtLeastOneSource() {
        String group = "{'name':'Contract EMEA','sources':[" + LOCATION + "],'reason':'Split by region.'}";
        assertThat(validator.validateAiGroup(json(group))).isEmpty();
        assertThat(validator.validateAiGroup(json(group.replace(",'reason':'Split by region.'", ""))))
                .isNotEmpty();
        assertThat(validator.validateAiGroup(json(group.replace(LOCATION, "")))).isNotEmpty();
    }
}
