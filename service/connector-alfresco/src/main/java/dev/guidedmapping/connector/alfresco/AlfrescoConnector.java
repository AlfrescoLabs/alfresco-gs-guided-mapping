package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/** The Alfresco connector. It only reads, through the REST API v1, the Search API and the Discovery API. */
public class AlfrescoConnector implements Connector {

    static final String SCHEMA_TAGS_KEY = "alfresco.schemaTags";

    static final String CREATED_DATE_PROPERTY = "cm:created";

    /** The category roots of a new Alfresco repository. */
    static final List<String> DEFAULT_CATEGORY_ROOTS =
            List.of("Regions", "Languages", "Software Document Classification", "Tags");

    @Override
    public String id() {
        return "alfresco";
    }

    @Override
    public String namingColumn() {
        return "alfresco";
    }

    @Override
    public String createdDateProperty() {
        return CREATED_DATE_PROPERTY;
    }

    @Override
    public List<String> defaultCategoryRoots() {
        return DEFAULT_CATEGORY_ROOTS;
    }

    @Override
    public ConnectionInfo testConnection(ConnectionSettings settings) {
        return DiscoveryReader.read(new AlfrescoApi(settings));
    }

    @Override
    public RepositorySchema readSchema(ConnectionSettings settings) {
        RepositorySchema schema = new SchemaReader(new AlfrescoApi(settings)).read();
        settings.session().put(SCHEMA_TAGS_KEY, schema.tags());
        return schema;
    }

    @Override
    public Optional<SchemaItem> lookup(ConnectionSettings settings, LookupKind kind, String value) {
        return new Lookup(new AlfrescoApi(settings)).find(kind, value);
    }

    @Override
    public Map<String, CountResult> countExact(ConnectionSettings settings, List<NeutralSource> sources) {
        return new IndexCounter(new AlfrescoApi(settings)).count(sources);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Sample sample(ConnectionSettings settings, int size, RandomGenerator random) {
        List<TagItem> tags = settings.session().get(SCHEMA_TAGS_KEY, List.class).orElse(List.of());
        return new DbidSampler(new AlfrescoApi(settings), tags).sample(size, random);
    }

    @Override
    public List<CategoryItem> categorySubtree(ConnectionSettings settings, String categoryId) {
        AlfrescoApi api = new AlfrescoApi(settings);
        String rootPath = CategoryReader.pathOf(api, categoryId);
        return CategoryReader.read(api, categoryId, rootPath, settings.limits().maxCategoryNodes(), Integer.MAX_VALUE)
                .categories();
    }
}
