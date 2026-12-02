package dev.guidedmapping.app.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import java.net.URI;
import org.junit.jupiter.api.Test;

class IdentityNormaliserTest {

    @Test
    void schemeHostDefaultPortSlashAndAlfrescoAreNormalised() {
        assertThat(IdentityNormaliser.normaliseBaseUrl("HTTPS://Host:443/alfresco/"))
                .isEqualTo(URI.create("https://host"));
    }

    @Test
    void otherPortsAreKept() {
        assertThat(IdentityNormaliser.normaliseBaseUrl("http://alfresco:8080/"))
                .isEqualTo(URI.create("http://alfresco:8080"));
    }

    @Test
    void userNameIsPartOfTheIdentity() {
        URI url = IdentityNormaliser.normaliseBaseUrl("https://host");
        assertThat(IdentityNormaliser.identity("alfresco", url, "admin"))
                .isEqualTo("alfresco|https://host|admin")
                .isNotEqualTo(IdentityNormaliser.identity("alfresco", url, "reader"));
    }

    @Test
    void queryFragmentAndUserInfoAreRejected() {
        for (String url : new String[] {"https://h/?a=1", "https://h/#x", "https://u:p@h/", "ftp://h", "not a url"}) {
            assertThatThrownBy(() -> IdentityNormaliser.normaliseBaseUrl(url))
                    .isInstanceOfSatisfying(
                            RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_REQUEST));
        }
    }

    @Test
    void loopbackHosts() {
        assertThat(IdentityNormaliser.isLoopbackHost(URI.create("http://localhost:8080")))
                .isTrue();
        assertThat(IdentityNormaliser.isLoopbackHost(URI.create("http://127.0.0.2")))
                .isTrue();
        assertThat(IdentityNormaliser.isLoopbackHost(URI.create("http://[::1]:8080")))
                .isTrue();
        assertThat(IdentityNormaliser.isLoopbackHost(URI.create("http://alfresco:8080")))
                .isFalse();
    }
}
