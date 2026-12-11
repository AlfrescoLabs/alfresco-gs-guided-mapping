package dev.guidedmapping.connector.api;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/** A repository connector. Matching, flags and export live in the core, so a connector only reads. */
public interface Connector {

    /** Connector id, for example {@code alfresco}. */
    String id();

    /** Column key of this connector in the naming table. */
    String namingColumn();

    /** The property that holds the creation date of an item, for example {@code cm:created}. */
    String createdDateProperty();

    /**
     * First-level category paths that the repository creates by default; they give no rule group. The values
     * are compared with {@link CategoryItem#path()}.
     */
    List<String> defaultCategoryRoots();

    ConnectionInfo testConnection(ConnectionSettings settings);

    RepositorySchema readSchema(ConnectionSettings settings);

    Optional<SchemaItem> lookup(ConnectionSettings settings, LookupKind kind, String value);

    /** Exact index counts; the key of the result is {@link NeutralSource#key()}. */
    Map<String, CountResult> countExact(ConnectionSettings settings, List<NeutralSource> sources);

    Sample sample(ConnectionSettings settings, int size, RandomGenerator random);

    /** All descendants of a category, capped by the category node limit. */
    List<CategoryItem> categorySubtree(ConnectionSettings settings, String categoryId);
}
