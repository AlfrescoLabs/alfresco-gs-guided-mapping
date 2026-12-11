package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static dev.guidedmapping.connector.alfresco.StubSettings.list;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.model.AspectItem;
import dev.guidedmapping.connector.api.model.CapHit;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class SchemaReaderTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String API = AlfrescoApi.API;

    /** Empty answers for every call of a schema read; tests add more specific stubs on top. */
    @BeforeEach
    void emptyRepository() {
        server.stubFor(post(urlPathEqualTo(AlfrescoApi.SEARCH)).willReturn(okJson(list())));
        server.stubFor(get(urlPathEqualTo(API + "/types")).willReturn(okJson(list())));
        server.stubFor(get(urlPathEqualTo(API + "/aspects")).willReturn(okJson(list())));
        server.stubFor(get(urlPathEqualTo(API + "/tags")).willReturn(okJson(list())));
        server.stubFor(
                get(urlPathEqualTo(API + "/categories/-root-/subcategories")).willReturn(okJson(list())));
        // No model folder: every property counts as tokenised.
        server.stubFor(get(urlPathEqualTo(API + "/nodes/-root-")).willReturn(notFound()));
    }

    private static String folderQuery(String root, int depth) {
        return "PATH:\"" + root + "/*".repeat(depth) + "\" AND TYPE:\"cm:folder\"";
    }

    private static void stubFolders(String root, int depth, String... folders) {
        server.stubFor(post(urlPathEqualTo(AlfrescoApi.SEARCH))
                .withRequestBody(matchingJsonPath("$.query.query", equalTo(folderQuery(root, depth))))
                .willReturn(okJson(list(folders))));
    }

    private static String folder(String id, String parentPath, String name) {
        return """
                {"id": "%s", "name": "%s", "isFolder": true, "nodeType": "cm:folder", "path": {"name": "%s"}}
                """.formatted(id, name, parentPath);
    }

    private static RepositorySchema read(SchemaLimits limits, List<String> roots) {
        return new SchemaReader(new AlfrescoApi(StubSettings.of(server, limits, roots))).read();
    }

    @Test
    void folderCapCutsLevelTwoAndSkipsLevelThree() {
        String sites = "/Company Home/Sites";
        stubFolders(
                StubSettings.SITES_ROOT,
                1,
                folder("f1", sites + "/legal/documentLibrary", "Contracts"),
                folder("f2", sites + "/finance/documentLibrary", "Invoices"));
        stubFolders(
                StubSettings.SITES_ROOT,
                2,
                folder("f3", sites + "/legal/documentLibrary/Contracts", "2024"),
                folder("f4", sites + "/finance/documentLibrary/Invoices", "2023"));
        stubFolders(StubSettings.SITES_ROOT, 3, folder("f5", sites + "/legal/documentLibrary/Contracts/2024", "Q1"));

        RepositorySchema schema = read(new SchemaLimits(3, 3, 1000, 1000, 5, 100), List.of(StubSettings.SITES_ROOT));

        assertThat(schema.locations())
                .containsExactly(
                        new LocationItem("f1", "/Sites/legal/documentLibrary/Contracts", "legal / Contracts", 1),
                        new LocationItem("f2", "/Sites/finance/documentLibrary/Invoices", "finance / Invoices", 1),
                        new LocationItem(
                                "f3", "/Sites/legal/documentLibrary/Contracts/2024", "legal / Contracts / 2024", 2));
        assertThat(schema.caps()).containsExactly(new CapHit(CapHit.Cap.FOLDERS, 3, 2));
        server.verify(
                1,
                postRequestedFor(urlPathEqualTo(AlfrescoApi.SEARCH))
                        .withRequestBody(
                                matchingJsonPath("$.query.query", equalTo(folderQuery(StubSettings.SITES_ROOT, 2)))));
        server.verify(
                0,
                postRequestedFor(urlPathEqualTo(AlfrescoApi.SEARCH))
                        .withRequestBody(
                                matchingJsonPath("$.query.query", equalTo(folderQuery(StubSettings.SITES_ROOT, 3)))));
    }

    @Test
    void duplicateFoldersAreRemoved() {
        String legal = "/Company Home/Sites/legal/documentLibrary";
        stubFolders(StubSettings.SITES_ROOT, 1, folder("f1", legal, "Contracts"), folder("f1", legal, "Contracts"));
        stubFolders(
                StubSettings.SHARED_ROOT,
                1,
                folder("f1", legal, "Contracts"),
                folder("f6", "/Company Home/Shared", "Policies"));

        RepositorySchema schema = read(
                new SchemaLimits(2000, 1, 1000, 1000, 5, 100),
                List.of(StubSettings.SITES_ROOT, StubSettings.SHARED_ROOT));

        assertThat(schema.locations())
                .containsExactly(
                        new LocationItem("f1", "/Sites/legal/documentLibrary/Contracts", "legal / Contracts", 1),
                        new LocationItem("f6", "/Shared/Policies", "Shared / Policies", 1));
        assertThat(schema.caps()).isEmpty();
    }

    @Test
    void excludedNamespacesAreSkippedAndDataTypesMapped() {
        server.stubFor(get(urlPathEqualTo(API + "/types"))
                .withQueryParam("include", equalTo("properties"))
                .willReturn(okJson(list("""
                        {"id": "cm:content", "title": "Content",
                         "model": {"id": "cm:contentmodel", "namespaceUri": "http://www.alfresco.org/model/content/1.0"},
                         "properties": [{"id": "cm:name", "dataType": "d:text"}]}
                        """, """
                        {"id": "acme:contract", "title": "Contract", "parentId": "cm:content",
                         "model": {"id": "acme:model", "namespaceUri": "http://www.acme.com/model/1.0"},
                         "properties": [{"id": "acme:number", "dataType": "d:text"}]}
                        """))));
        server.stubFor(get(urlPathEqualTo(API + "/types/cm:content")).willReturn(serverError()));
        server.stubFor(get(urlPathEqualTo(API + "/types/acme:contract")).willReturn(okJson("""
                        {"entry": {
                          "id": "acme:contract", "title": "Contract", "parentId": "cm:content",
                          "mandatoryAspects": ["acme:regional", "cm:titled"],
                          "properties": [
                            {"id": "cm:name", "title": "Name", "dataType": "d:text"},
                            {"id": "acme:number", "title": "Contract number", "dataType": "d:text"},
                            {"id": "acme:pages", "title": "Pages", "dataType": "d:int"},
                            {"id": "acme:signedOn", "title": "Signed on", "dataType": "d:date"},
                            {"id": "acme:partner", "title": "Partner", "dataType": "d:noderef"},
                            {"id": "acme:country", "title": "Country", "dataType": "d:text"}
                          ]
                        }}
                        """)));
        server.stubFor(get(urlPathEqualTo(API + "/aspects"))
                .withQueryParam("include", equalTo("properties"))
                .willReturn(okJson(list("""
                        {"id": "cm:titled", "title": "Titled",
                         "model": {"id": "cm:contentmodel", "namespaceUri": "http://www.alfresco.org/model/content/1.0"},
                         "properties": [{"id": "cm:title", "dataType": "d:mltext"}]}
                        """, """
                        {"id": "acme:regional", "title": "Regional",
                         "model": {"id": "acme:model", "namespaceUri": "http://www.acme.com/model/1.0"},
                         "properties": [{"id": "acme:country", "title": "Country", "dataType": "d:text"}]}
                        """))));

        RepositorySchema schema = read(SchemaLimits.defaults(), List.of(StubSettings.SITES_ROOT));

        assertThat(schema.types())
                .containsExactly(new TypeItem(
                        "acme:contract",
                        "Contract",
                        "cm:content",
                        List.of("acme:regional", "cm:titled"),
                        List.of("acme:number", "acme:pages", "acme:signedOn", "acme:partner"),
                        true));
        assertThat(schema.aspects())
                .containsExactly(new AspectItem("acme:regional", "Regional", List.of("acme:country")));
        PropertyOwner contract = new PropertyOwner(PropertyOwner.Kind.TYPE, "acme:contract");
        assertThat(property(schema, "acme:pages"))
                .isEqualTo(new PropertyItem("acme:pages", "Pages", DataType.INTEGER, "d:int", contract, "true"));
        assertThat(property(schema, "acme:signedOn").dataType()).isEqualTo(DataType.DATE);
        assertThat(property(schema, "acme:partner").dataType()).isEqualTo(DataType.STRING);
        assertThat(property(schema, "acme:partner").repositoryType()).isEqualTo("d:noderef");
        assertThat(property(schema, "acme:country").owner())
                .isEqualTo(new PropertyOwner(PropertyOwner.Kind.ASPECT, "acme:regional"));
        assertThat(property(schema, "cm:name").owner()).isEqualTo(PropertyOwner.common());
        assertThat(schema.properties()).hasSize(CommonProperties.ALL.size() + 5);
        assertThat(property(schema, "cm:title").owner()).isEqualTo(PropertyOwner.common());

        server.verify(1, getRequestedFor(urlPathEqualTo(API + "/types/acme:contract")));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/types/cm:content")));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/aspects/acme:regional")));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/aspects/cm:titled")));
    }

    @Test
    void folderBelowACustomRootHasItsDepthBelowThatRoot() {
        String root = "/app:company_home/cm:Projects/cm:Alpha";
        stubFolders(root, 1, folder("p1", "/Company Home/Projects/Alpha", "Plans"));
        stubFolders(root, 2, folder("p2", "/Company Home/Projects/Alpha/Plans", "2025"));

        RepositorySchema schema = read(new SchemaLimits(2000, 2, 1000, 1000, 5, 100), List.of(root));

        assertThat(schema.locations())
                .containsExactly(
                        new LocationItem("p1", "/Projects/Alpha/Plans", "Projects / Alpha / Plans", 1),
                        new LocationItem("p2", "/Projects/Alpha/Plans/2025", "Projects / Alpha / Plans / 2025", 2));
    }

    @Test
    void documentFlagFollowsTheParentTypes() {
        server.stubFor(get(urlPathEqualTo(API + "/types"))
                .withQueryParam("include", equalTo("properties"))
                .willReturn(okJson(list(
                        type("acme:contract", "cm:content"),
                        type("acme:special", "acme:contract"),
                        type("acme:project", "cm:folder"),
                        type("acme:record", "rma:record"),
                        type("acme:otherRecord", "rma:record"),
                        type("acme:orphan", null)))));
        for (String qname :
                List.of("acme:contract", "acme:special", "acme:project", "acme:record", "acme:otherRecord")) {
            stubTypeDetail(qname);
        }
        server.stubFor(get(urlPathEqualTo(API + "/types/acme:orphan"))
                .willReturn(okJson("{\"entry\": {\"id\": \"acme:orphan\", \"properties\": []}}")));
        // rma:record is in a skipped model; it is read once, for both of its subtypes.
        server.stubFor(get(urlPathEqualTo(API + "/types/rma:record"))
                .willReturn(okJson("{\"entry\": {\"id\": \"rma:record\", \"parentId\": \"cm:content\"}}")));
        server.stubFor(get(urlPathEqualTo(API + "/types/cm:content")).willReturn(serverError()));
        server.stubFor(get(urlPathEqualTo(API + "/types/cm:folder")).willReturn(serverError()));

        RepositorySchema schema = read(SchemaLimits.defaults(), List.of(StubSettings.SITES_ROOT));

        assertThat(schema.types())
                .extracting(TypeItem::qname, TypeItem::document)
                .containsExactly(
                        Tuple.tuple("acme:contract", true),
                        Tuple.tuple("acme:special", true),
                        Tuple.tuple("acme:project", false),
                        Tuple.tuple("acme:record", true),
                        Tuple.tuple("acme:otherRecord", true),
                        Tuple.tuple("acme:orphan", false));
        server.verify(1, getRequestedFor(urlPathEqualTo(API + "/types/rma:record")));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/types/cm:content")));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/types/cm:folder")));
    }

    private static String type(String qname, String parent) {
        String parentField = parent == null ? "" : ", \"parentId\": \"" + parent + "\"";
        return """
                {"id": "%s"%s,
                 "model": {"id": "acme:model", "namespaceUri": "http://www.acme.com/model/1.0"},
                 "properties": []}
                """.formatted(qname, parentField);
    }

    private static void stubTypeDetail(String qname) {
        server.stubFor(get(urlPathEqualTo(API + "/types/" + qname))
                .willReturn(okJson("{\"entry\": {\"id\": \"%s\", \"parentId\": \"%s\", \"properties\": []}}"
                        .formatted(qname, parentOf(qname)))));
    }

    private static String parentOf(String qname) {
        return switch (qname) {
            case "acme:contract" -> "cm:content";
            case "acme:special" -> "acme:contract";
            case "acme:project" -> "cm:folder";
            default -> "rma:record";
        };
    }

    @Test
    void tagCapStopsTheTagList() {
        server.stubFor(get(urlPathEqualTo(API + "/tags"))
                .willReturn(okJson(list(
                        "{\"id\": \"t1\", \"tag\": \"signed\"}",
                        "{\"id\": \"t2\", \"tag\": \"urgent\"}",
                        "{\"id\": \"t3\", \"tag\": \"draft\"}"))));

        RepositorySchema schema = read(new SchemaLimits(2000, 3, 2, 1000, 5, 100), List.of(StubSettings.SITES_ROOT));

        assertThat(schema.tags()).containsExactly(new TagItem("t1", "signed"), new TagItem("t2", "urgent"));
        assertThat(schema.caps()).containsExactly(new CapHit(CapHit.Cap.TAGS, 2, null));
    }

    @Test
    void onlyCategoriesWithChildrenAreListed() {
        server.stubFor(get(urlPathEqualTo(API + "/categories/-root-/subcategories"))
                .willReturn(okJson(list(
                        "{\"id\": \"hr\", \"name\": \"HR\", \"hasChildren\": true}",
                        "{\"id\": \"regions\", \"name\": \"Regions\", \"hasChildren\": false}"))));
        server.stubFor(get(urlPathEqualTo(API + "/categories/hr/subcategories"))
                .willReturn(okJson(list("{\"id\": \"p1\", \"name\": \"Personnel\", \"hasChildren\": false}"))));

        RepositorySchema schema = read(SchemaLimits.defaults(), List.of(StubSettings.SITES_ROOT));

        assertThat(schema.categories())
                .containsExactly(
                        new CategoryItem("hr", "HR", null),
                        new CategoryItem("regions", "Regions", null),
                        new CategoryItem("p1", "HR/Personnel", "hr"));
        server.verify(0, getRequestedFor(urlPathEqualTo(API + "/categories/regions/subcategories")));
    }

    private static PropertyItem property(RepositorySchema schema, String qname) {
        return schema.properties().stream()
                .filter(item -> item.qname().equals(qname))
                .findFirst()
                .orElseThrow();
    }
}
