package dev.guidedmapping.app.connectors;

import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** All connector beans, by id. */
@Component
public class ConnectorRegistry {

    private final Map<String, Connector> connectors = new LinkedHashMap<>();

    public ConnectorRegistry(List<Connector> connectors) {
        connectors.forEach(connector -> this.connectors.put(connector.id(), connector));
    }

    public Connector get(String id) {
        Connector connector = connectors.get(id);
        if (connector == null) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Unknown connector " + id);
        }
        return connector;
    }

    public List<Connector> all() {
        return List.copyOf(connectors.values());
    }
}
