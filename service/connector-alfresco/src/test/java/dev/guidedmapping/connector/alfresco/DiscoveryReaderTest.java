package dev.guidedmapping.connector.alfresco;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.unauthorized;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscoveryReaderTest {

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @BeforeEach
    void signedInUser() {
        server.stubFor(get(urlPathEqualTo(AlfrescoApi.API + "/people/-me-"))
                .willReturn(okJson("{\"entry\": {\"id\": \"admin\", \"firstName\": \"Administrator\"}}")));
    }

    private static void stubDiscovery(String edition, String version) {
        server.stubFor(get(urlPathEqualTo(AlfrescoApi.DISCOVERY)).willReturn(okJson("""
                        {"entry": {"repository": {
                          "id": "a1b2", "edition": "%s",
                          "version": {%s, "hotfix": "0", "schema": 19000, "label": "r1", "display": "x"},
                          "status": {"isReadOnly": false}
                        }}}
                        """.formatted(edition, version))));
    }

    private static ConnectionInfo read() {
        return DiscoveryReader.read(new AlfrescoApi(StubSettings.of(server)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Community", "Enterprise"})
    void everyEditionIsAlfrescoContentServices(String edition) {
        stubDiscovery(edition, "\"major\": \"7\", \"minor\": \"4\", \"patch\": \"2\"");

        assertThat(read()).isEqualTo(new ConnectionInfo("Alfresco Content Services", "7.4.2", "localhost", "admin"));
    }

    @Test
    void versionIsMajorMinorPatch() {
        stubDiscovery("Community", "\"major\": \"25\", \"minor\": \"3\", \"patch\": \"0\"");

        assertThat(read().version()).isEqualTo("25.3.0");
    }

    @Test
    void missingPatchCountsAsZero() {
        stubDiscovery("Enterprise", "\"major\": \"23\", \"minor\": \"1\"");

        assertThat(read().version()).isEqualTo("23.1.0");
    }

    @Test
    void wrongCredentialsGiveSignInFailed() {
        server.stubFor(get(urlPathEqualTo(AlfrescoApi.DISCOVERY)).willReturn(unauthorized()));

        assertThatThrownBy(DiscoveryReaderTest::read)
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SIGN_IN_FAILED));
    }
}
