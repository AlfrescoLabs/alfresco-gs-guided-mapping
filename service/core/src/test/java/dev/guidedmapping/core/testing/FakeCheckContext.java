package dev.guidedmapping.core.testing;

import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.core.check.CheckContext;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** A check context over a {@link FakeConnector}, with in-memory caches. */
public class FakeCheckContext implements CheckContext {

    private final FakeConnector connector;
    private RepositorySchema schema;
    private Sample sample;
    private final Set<String> earlier = new HashSet<>();
    private final Map<String, CountResult> counts = new HashMap<>();
    private final Map<String, SchemaItem> lookups = new HashMap<>();

    public FakeCheckContext(FakeConnector connector, RepositorySchema schema) {
        this.connector = connector;
        this.schema = schema;
    }

    public Set<String> earlier() {
        return earlier;
    }

    public void replaceSample(Sample value) {
        sample = value;
    }

    @Override
    public RepositorySchema schema() {
        if (schema == null) {
            throw new RepositoryException(ErrorCode.NO_SCHEMA, "no schema");
        }
        return schema;
    }

    @Override
    public Set<String> earlierSourceKeys() {
        return earlier;
    }

    @Override
    public Sample sampleOrTake(Supplier<Sample> taker) {
        if (sample == null) {
            sample = taker.get();
        }
        return sample;
    }

    @Override
    public Map<String, CountResult> countCache() {
        return counts;
    }

    @Override
    public Map<String, SchemaItem> lookupCache() {
        return lookups;
    }

    @Override
    public Connector connector() {
        return connector;
    }

    @Override
    public ConnectionSettings settings() {
        return new ConnectionSettings(
                URI.create("https://alfresco.acme.com"),
                "admin",
                "x".toCharArray(),
                null,
                SchemaLimits.defaults(),
                List.of(),
                List.of(),
                Duration.ofSeconds(30),
                Duration.ofSeconds(60),
                25,
                100,
                10000,
                null);
    }

    @Override
    public ConnectionInfo info() {
        return new ConnectionInfo("Alfresco Content Services", "7.4.2", "alfresco.acme.com", "admin");
    }
}
