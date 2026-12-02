package dev.guidedmapping.app.connectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.core.testing.FakeConnector;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectorRegistryTest {

    private final ConnectorRegistry registry = new ConnectorRegistry(List.of(new FakeConnector()));

    @Test
    void findsTheConnectorById() {
        assertThat(registry.get("fake").id()).isEqualTo("fake");
        assertThat(registry.all()).hasSize(1);
    }

    @Test
    void unknownIdIsInvalid() {
        assertThatThrownBy(() -> registry.get("nuxeo"))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_REQUEST));
    }
}
