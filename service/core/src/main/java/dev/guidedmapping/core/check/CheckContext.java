package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** What a check needs from one connection. The application implements it per connection. */
public interface CheckContext {

    /** The last schema read; throws {@code NO_SCHEMA} when there is none. */
    RepositorySchema schema();

    Set<String> earlierSourceKeys();

    /** The current shared sample; takes one with {@code taker} when none exists yet. */
    Sample sampleOrTake(Supplier<Sample> taker);

    Map<String, CountResult> countCache();

    Map<String, SchemaItem> lookupCache();

    Connector connector();

    ConnectionSettings settings();

    ConnectionInfo info();
}
