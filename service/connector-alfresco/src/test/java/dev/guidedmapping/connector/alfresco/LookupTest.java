package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static dev.guidedmapping.connector.alfresco.StubSettings.list;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class LookupTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String API = AlfrescoApi.API;
    private static final String CONTRACTS = "Sites/legal/documentLibrary/Contracts";

    private static Optional<SchemaItem> find(LookupKind kind, String value) {
        return new Lookup(new AlfrescoApi(StubSettings.of(server))).find(kind, value);
    }

    @Test
    void locationByDisplayPath() {
        server.stubFor(get(urlPathEqualTo(API + "/nodes/-root-"))
                .withQueryParam("relativePath", equalTo(CONTRACTS))
                .willReturn(okJson("{\"entry\": {\"id\": \"f1\", \"name\": \"Contracts\", \"isFolder\": true}}")));

        assertThat(find(LookupKind.LOCATION, "legal / Contracts"))
                .contains(new LocationItem("f1", "/" + CONTRACTS, "legal / Contracts", 1));
        assertThat(find(LookupKind.LOCATION, "/" + CONTRACTS))
                .contains(new LocationItem("f1", "/" + CONTRACTS, "legal / Contracts", 1));
    }

    @Test
    void locationNotFoundOrNotAFolder() {
        server.stubFor(get(urlPathEqualTo(API + "/nodes/-root-")).willReturn(notFound()));
        server.stubFor(get(urlPathEqualTo(API + "/nodes/-root-"))
                .withQueryParam("relativePath", equalTo(CONTRACTS + "/a.pdf"))
                .willReturn(okJson("{\"entry\": {\"id\": \"d1\", \"name\": \"a.pdf\", \"isFolder\": false}}")));

        assertThat(find(LookupKind.LOCATION, "legal / Missing")).isEmpty();
        assertThat(find(LookupKind.LOCATION, "legal / Contracts / a.pdf")).isEmpty();
    }

    @Test
    void tagByNameIgnoringCase() {
        server.stubFor(get(urlPathEqualTo(API + "/tags"))
                .withQueryParam("where", equalTo("(tag='Signed')"))
                .willReturn(okJson(list("{\"id\": \"t1\", \"tag\": \"signed\"}"))));
        server.stubFor(get(urlPathEqualTo(API + "/tags"))
                .withQueryParam("where", equalTo("(tag='urgent')"))
                .willReturn(okJson(list())));

        assertThat(find(LookupKind.TAG, "Signed")).contains(new TagItem("t1", "signed"));
        assertThat(find(LookupKind.TAG, "urgent")).isEmpty();
    }

    @Test
    void tagNotFound() {
        server.stubFor(get(urlPathEqualTo(API + "/tags")).willReturn(notFound()));

        assertThat(find(LookupKind.TAG, "signed")).isEmpty();
    }

    @Test
    void categoryByPathOneLevelAtATime() {
        server.stubFor(get(urlPathEqualTo(API + "/categories/-root-/subcategories"))
                .willReturn(okJson(list(
                        "{\"id\": \"fin\", \"name\": \"Finance\", \"hasChildren\": false}",
                        "{\"id\": \"hr\", \"name\": \"HR\", \"hasChildren\": true}"))));
        server.stubFor(get(urlPathEqualTo(API + "/categories/hr/subcategories"))
                .willReturn(okJson(list("{\"id\": \"p1\", \"name\": \"Personnel\", \"hasChildren\": false}"))));

        assertThat(find(LookupKind.CATEGORY, "hr/personnel")).contains(new CategoryItem("p1", "HR/Personnel", "hr"));
        assertThat(find(LookupKind.CATEGORY, "HR")).contains(new CategoryItem("hr", "HR", null));
        assertThat(find(LookupKind.CATEGORY, "HR/Missing")).isEmpty();
        assertThat(find(LookupKind.CATEGORY, "Missing")).isEmpty();
    }

    @Test
    void propertyOnAnAspectOrAType() {
        server.stubFor(get(urlPathEqualTo(API + "/aspects"))
                .willReturn(okJson(list("{\"id\": \"cm:titled\"}", "{\"id\": \"acme:regional\"}"))));
        server.stubFor(get(urlPathEqualTo(API + "/aspects/acme:regional")).willReturn(okJson("""
                        {"entry": {"id": "acme:regional", "properties": [
                          {"id": "acme:country", "title": "Country", "dataType": "d:text"}
                        ]}}
                        """)));
        server.stubFor(get(urlPathEqualTo(API + "/types")).willReturn(okJson(list("{\"id\": \"acme:invoice\"}"))));
        server.stubFor(get(urlPathEqualTo(API + "/types/acme:invoice")).willReturn(okJson("""
                        {"entry": {"id": "acme:invoice", "properties": [
                          {"id": "acme:amount", "title": "Amount", "dataType": "d:double"}
                        ]}}
                        """)));
        // The model file sets acme:country as not tokenised.
        server.stubFor(get(urlPathEqualTo(API + "/nodes/-root-"))
                .withQueryParam("relativePath", equalTo("Data Dictionary/Models"))
                .willReturn(okJson("{\"entry\": {\"id\": \"models\"}}")));
        server.stubFor(get(urlPathEqualTo(API + "/nodes/models/children"))
                .willReturn(okJson(list("{\"id\": \"m1\", \"name\": \"acme-model.xml\"}"))));
        server.stubFor(get(urlPathEqualTo(API + "/nodes/m1/content"))
                .willReturn(aResponse().withHeader("Content-Type", "text/xml").withBody("""
                                <model name="acme:model" xmlns="http://www.alfresco.org/model/dictionary/1.0">
                                  <property name="acme:country">
                                    <type>d:text</type>
                                    <index enabled="true"><tokenised>false</tokenised></index>
                                  </property>
                                </model>
                                """)));

        assertThat(find(LookupKind.PROPERTY, "acme:country"))
                .contains(new PropertyItem(
                        "acme:country",
                        "Country",
                        DataType.STRING,
                        "d:text",
                        new PropertyOwner(PropertyOwner.Kind.ASPECT, "acme:regional"),
                        "false"));
        assertThat(find(LookupKind.PROPERTY, "acme:amount"))
                .contains(new PropertyItem(
                        "acme:amount",
                        "Amount",
                        DataType.DECIMAL,
                        "d:double",
                        new PropertyOwner(PropertyOwner.Kind.TYPE, "acme:invoice"),
                        "true"));
        assertThat(find(LookupKind.PROPERTY, "acme:missing")).isEmpty();
    }

    @Test
    void propertyWithoutPrefixMakesNoCall() {
        assertThat(find(LookupKind.PROPERTY, "country")).isEmpty();
        server.verify(0, anyRequestedFor(anyUrl()));
    }
}
