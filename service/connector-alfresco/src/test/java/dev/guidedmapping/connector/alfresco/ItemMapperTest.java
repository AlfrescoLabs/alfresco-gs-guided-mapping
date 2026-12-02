package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.JsonNode;

class ItemMapperTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String TAGS = AlfrescoApi.API + "/tags/";

    private static final String DOCUMENT = """
            {
              "id": "n1",
              "name": "contract.pdf",
              "nodeType": "acme:contract",
              "createdAt": "2024-01-31T09:15:00.000+0000",
              "modifiedAt": "2024-02-01T10:00:00.000+0000",
              "createdByUser": {"id": "jdoe", "displayName": "John Doe"},
              "path": {"name": "/Company Home/Sites/legal/documentLibrary/Contracts"},
              "aspectNames": ["cm:titled", "acme:regional"],
              "properties": {
                "cm:title": "Contract",
                "acme:amount": 1200.5,
                "acme:pages": 12,
                "acme:signed": true,
                "acme:note": null,
                "acme:codes": ["A", "B"],
                "cm:content": {"mimeType": "application/pdf", "sizeInBytes": 1024},
                "cm:taggable": ["workspace://SpacesStore/t1", "t2", "workspace://SpacesStore/t9"],
                "cm:categories": ["workspace://SpacesStore/c1", "c2"]
              }
            }
            """;

    private ConnectionSettings settings;
    private ItemMapper mapper;

    @BeforeEach
    void mapper() {
        server.stubFor(get(urlPathEqualTo(TAGS + "t2"))
                .willReturn(okJson("{\"entry\": {\"id\": \"t2\", \"tag\": \"urgent\"}}")));
        server.stubFor(get(urlPathEqualTo(TAGS + "t9")).willReturn(notFound()));
        settings = StubSettings.of(server);
        mapper = new ItemMapper(new AlfrescoApi(settings), List.of(new TagItem("t1", "signed")));
    }

    private static JsonNode document() {
        return AlfrescoApi.MAPPER.readTree(DOCUMENT);
    }

    @Test
    void nodeFieldsBecomeCommonProperties() {
        SampleItem item = mapper.map(document(), 4);

        assertThat(item.nodeId()).isEqualTo("n1");
        assertThat(item.name()).isEqualTo("contract.pdf");
        assertThat(item.type()).isEqualTo("acme:contract");
        assertThat(item.primaryPath()).isEqualTo("/Sites/legal/documentLibrary/Contracts/contract.pdf");
        assertThat(item.aspects()).containsExactly("cm:titled", "acme:regional");
        assertThat(item.weight()).isEqualTo(4);
        assertThat(item.properties())
                .containsEntry("cm:name", "contract.pdf")
                .containsEntry("cm:created", "2024-01-31T09:15:00.000+0000")
                .containsEntry("cm:modified", "2024-02-01T10:00:00.000+0000")
                .containsEntry("cm:creator", "jdoe")
                .containsEntry("cm:title", "Contract");
    }

    @Test
    void propertyValuesKeepTheirJsonKind() {
        SampleItem item = mapper.map(document(), 1);

        assertThat(item.properties().get("acme:amount")).isEqualTo(1200.5);
        assertThat(item.properties().get("acme:pages")).isEqualTo(12);
        assertThat(item.properties().get("acme:signed")).isEqualTo(true);
        assertThat(item.properties()).containsKey("acme:note");
        assertThat(item.properties().get("acme:note")).isNull();
        assertThat(item.properties().get("acme:codes")).isEqualTo(List.of("A", "B"));
        // A JSON object is kept as its JSON text.
        assertThat((String) item.properties().get("cm:content")).contains("\"mimeType\"", "application/pdf", "1024");
    }

    @Test
    void tagIdsAreResolvedOnceAndNodeRefPrefixesStripped() {
        SampleItem first = mapper.map(document(), 1);
        SampleItem second = mapper.map(document(), 1);

        // t1 is a schema tag, t2 is resolved by the Tags API, t9 is unknown and dropped.
        assertThat(first.tags()).containsExactly("signed", "urgent");
        assertThat(second.tags()).containsExactly("signed", "urgent");
        assertThat(first.categoryIds()).containsExactly("c1", "c2");
        server.verify(0, getRequestedFor(urlPathEqualTo(TAGS + "t1")));
        server.verify(1, getRequestedFor(urlPathEqualTo(TAGS + "t2")));

        // The cache lives in the connection session, so a new mapper on the same connection reuses it.
        ItemMapper again = new ItemMapper(new AlfrescoApi(settings), List.of());
        assertThat(again.map(document(), 1).tags()).containsExactly("signed", "urgent");
        server.verify(1, getRequestedFor(urlPathEqualTo(TAGS + "t2")));
    }

    @Test
    void nodeIdKeepsTheLastSegment() {
        assertThat(ItemMapper.nodeId("workspace://SpacesStore/abc-123")).isEqualTo("abc-123");
        assertThat(ItemMapper.nodeId("abc-123")).isEqualTo("abc-123");
    }

    @Test
    void documentInCompanyHomeGetsASingleSlash() {
        JsonNode node = AlfrescoApi.MAPPER.readTree(
                "{\"id\":\"n2\",\"name\":\"root.txt\",\"path\":{\"name\":\"/Company Home\"},\"properties\":{}}");
        SampleItem item = mapper.map(node, 1);
        assertThat(item.primaryPath()).isEqualTo("/root.txt");
    }
}
