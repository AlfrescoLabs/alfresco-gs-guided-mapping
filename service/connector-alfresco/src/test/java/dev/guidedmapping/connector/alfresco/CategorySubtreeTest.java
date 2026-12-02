package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.model.CategoryItem;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class CategorySubtreeTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String CATEGORIES = AlfrescoApi.API + "/categories/";

    @Test
    void subtreePathsKeepTheParentPath() {
        server.stubFor(get(urlPathEqualTo(CATEGORIES + "-root-/subcategories"))
                .willReturn(okJson(StubSettings.list(
                        "{\"id\":\"hr\",\"name\":\"HR\",\"parentId\":\"-root-\",\"hasChildren\":true}"))));
        server.stubFor(get(urlPathEqualTo(CATEGORIES + "personnel"))
                .willReturn(okJson("{\"entry\":{\"id\":\"personnel\",\"name\":\"Personnel\",\"parentId\":\"hr\"}}")));
        server.stubFor(get(urlPathEqualTo(CATEGORIES + "hr"))
                .willReturn(okJson("{\"entry\":{\"id\":\"hr\",\"name\":\"HR\",\"parentId\":\"-root-\"}}")));
        server.stubFor(
                get(urlPathEqualTo(CATEGORIES + "personnel/subcategories"))
                        .willReturn(
                                okJson(
                                        StubSettings.list(
                                                "{\"id\":\"payroll\",\"name\":\"Payroll\",\"parentId\":\"personnel\",\"hasChildren\":false}"))));

        List<CategoryItem> subtree = new AlfrescoConnector().categorySubtree(StubSettings.of(server), "personnel");

        assertThat(subtree).containsExactly(new CategoryItem("payroll", "HR/Personnel/Payroll", "personnel"));
    }
}
