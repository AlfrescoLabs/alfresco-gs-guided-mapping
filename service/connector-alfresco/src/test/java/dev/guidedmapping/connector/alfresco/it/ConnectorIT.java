package dev.guidedmapping.connector.alfresco.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.alfresco.AlfrescoConnector;
import dev.guidedmapping.connector.alfresco.testing.JdkRepositoryHttp;
import dev.guidedmapping.connector.api.ConnectorSession;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.RepositoryHttp;
import dev.guidedmapping.connector.api.model.CapHit;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.connector.api.model.TagItem;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

/**
 * The Alfresco connector against the seeded test stack (issues 007 to 011): discovery, schema read,
 * lookup, index counts and the sample, on each Alfresco version.
 */
class ConnectorIT {

    private final AlfrescoConnector connector = new AlfrescoConnector();

    private static ConnectionSettings settings(AlfrescoStack stack, SchemaLimits limits, RepositoryHttp http) {
        return new ConnectionSettings(
                stack.baseUrl(),
                "admin",
                "admin".toCharArray(),
                http,
                limits,
                List.of("http://www\\.alfresco\\.org/.*"),
                List.of("/app:company_home/st:sites/*/cm:documentLibrary", "/app:company_home/app:shared"),
                Duration.ofSeconds(30),
                Duration.ofSeconds(60),
                25,
                100,
                10000,
                new ConnectorSession());
    }

    private static ConnectionSettings settings(AlfrescoStack stack) {
        return settings(stack, SchemaLimits.defaults(), stack.http());
    }

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void discovery(String version) {
        AlfrescoStack stack = AlfrescoStack.get(version);
        ConnectionInfo info = connector.testConnection(settings(stack));
        assertThat(info.product()).isEqualTo("Alfresco Content Services");
        assertThat(info.version()).startsWith(version.substring(0, version.lastIndexOf('.')));
        assertThat(info.readAs()).isEqualTo("admin");

        JdkRepositoryHttp wrong = new JdkRepositoryHttp(stack.baseUrl(), "admin", "wrong");
        assertThatThrownBy(() -> connector.testConnection(settings(stack, SchemaLimits.defaults(), wrong)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SIGN_IN_FAILED));
        JdkRepositoryHttp closed = new JdkRepositoryHttp(URI.create("http://localhost:1"), "admin", "admin");
        assertThatThrownBy(() -> connector.testConnection(settings(stack, SchemaLimits.defaults(), closed)))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.UNREACHABLE));
    }

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void schemaRead(String version) {
        AlfrescoStack stack = AlfrescoStack.get(version);
        Instant start = Instant.now();
        RepositorySchema schema = connector.readSchema(settings(stack));
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(10));

        assertThat(schema.locations())
                .extracting(LocationItem::display)
                .containsExactlyInAnyOrder(
                        "legal / Contracts",
                        "legal / Contracts / 2024",
                        "legal / Contracts / 2024 / Q1",
                        "finance / Invoices",
                        "hr / Staff");
        assertThat(schema.types())
                .extracting(type -> type.qname())
                .containsExactlyInAnyOrder("acme:contract", "acme:invoice");
        assertThat(schema.properties()).hasSize(15);
        PropertyItem country = schema.properties().stream()
                .filter(p -> p.qname().equals("acme:country"))
                .findFirst()
                .orElseThrow();
        assertThat(country.owner()).isEqualTo(new PropertyOwner(PropertyOwner.Kind.ASPECT, "acme:regional"));
        assertThat(country.tokenised()).isEqualTo("false");
        PropertyItem created = schema.properties().stream()
                .filter(p -> p.qname().equals("cm:created"))
                .findFirst()
                .orElseThrow();
        assertThat(created.owner().kind()).isEqualTo(PropertyOwner.Kind.COMMON);
        PropertyItem amount = schema.properties().stream()
                .filter(p -> p.qname().equals("acme:amount"))
                .findFirst()
                .orElseThrow();
        assertThat(amount.dataType()).isEqualTo(DataType.DECIMAL);
        assertThat(amount.owner()).isEqualTo(new PropertyOwner(PropertyOwner.Kind.TYPE, "acme:invoice"));
        assertThat(schema.tags()).extracting(TagItem::name).contains("signed", "urgent");
        assertThat(schema.categories()).extracting(CategoryItem::path).contains("HR", "HR/Personnel");
        assertThat(schema.tags().size() + schema.categories().size()).isGreaterThanOrEqualTo(4);

        SchemaLimits small = new SchemaLimits(2, 3, 1000, 1000, 5, 100);
        RepositorySchema capped = connector.readSchema(settings(stack, small, stack.http()));
        assertThat(capped.locations()).hasSize(2);
        assertThat(capped.caps()).contains(new CapHit(CapHit.Cap.FOLDERS, 2, 1));
    }

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void lookup(String version) {
        AlfrescoStack stack = AlfrescoStack.get(version);
        ConnectionSettings settings = settings(stack);
        assertThat(connector.lookup(settings, LookupKind.LOCATION, "legal / Contracts / 2024 / Q1 / Signed"))
                .hasValueSatisfying(item -> assertThat(((LocationItem) item).path())
                        .isEqualTo("/Sites/legal/documentLibrary/Contracts/2024/Q1/Signed"));
        assertThat(connector.lookup(settings, LookupKind.TAG, "signed")).isPresent();
        assertThat(connector.lookup(settings, LookupKind.CATEGORY, "HR/Personnel"))
                .hasValueSatisfying(item -> assertThat(((CategoryItem) item).id())
                        .isEqualTo(stack.seedIds().get("HR/Personnel")));
        assertThat(connector.lookup(settings, LookupKind.PROPERTY, "acme:vendor"))
                .hasValueSatisfying(
                        item -> assertThat(((PropertyItem) item).title()).isEqualTo("Vendor"));
        assertThat(connector.lookup(settings, LookupKind.LOCATION, "legal / Missing"))
                .isEmpty();
        assertThat(connector.lookup(settings, LookupKind.TAG, "missing-tag")).isEmpty();
    }

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void indexCounts(String version) {
        AlfrescoStack stack = AlfrescoStack.get(version);
        Map<String, String> ids = stack.seedIds();
        List<NeutralSource> sources = List.of(
                location("/Sites/legal/documentLibrary/Contracts", ids.get("legal/Contracts")),
                location("/Sites/finance/documentLibrary/Invoices", ids.get("finance/Invoices")),
                new NeutralSource(NeutralSource.Kind.TYPE, "acme:contract", null, null, null, null),
                new NeutralSource(NeutralSource.Kind.TYPE, "acme:invoice", null, null, null, null),
                new NeutralSource(NeutralSource.Kind.TAG, "signed", null, null, null, null),
                new NeutralSource(NeutralSource.Kind.CATEGORY, "HR/Personnel", null, null, null, null),
                new NeutralSource(NeutralSource.Kind.PROPERTY, "ES", "acme:country", null, DataType.STRING, "false"),
                new NeutralSource(NeutralSource.Kind.PROPERTY, "Ana", "cm:author", null, DataType.STRING, "true"));
        Instant start = Instant.now();
        Map<String, CountResult> counts = connector.countExact(settings(stack), sources);
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(10));
        assertThat(counts.get(sources.get(0).key())).isEqualTo(new CountResult.Exact(30));
        assertThat(counts.get(sources.get(1).key())).isEqualTo(new CountResult.Exact(21));
        assertThat(counts.get(sources.get(2).key())).isEqualTo(new CountResult.Exact(30));
        assertThat(counts.get(sources.get(3).key())).isEqualTo(new CountResult.Exact(20));
        assertThat(counts.get(sources.get(4).key())).isEqualTo(new CountResult.Exact(10));
        assertThat(counts.get(sources.get(5).key())).isEqualTo(new CountResult.Exact(10));
        assertThat(counts.get(sources.get(6).key())).isEqualTo(new CountResult.Exact(38));
        assertThat(counts).doesNotContainKey(sources.get(7).key());
    }

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void sample(String version) {
        AlfrescoStack stack = AlfrescoStack.get(version);
        Instant start = Instant.now();
        Sample sample = connector.sample(settings(stack), 100, new SplittableRandom(42));
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(30));
        assertThat(sample.total()).isGreaterThanOrEqualTo(60);
        assertThat(sample.items()).isNotEmpty().hasSizeLessThanOrEqualTo(100);
        assertThat(sample.items()).extracting(SampleItem::nodeId).doesNotHaveDuplicates();
        if (sample.method() == Sample.Method.DBID) {
            long weights = sample.items().stream().mapToLong(SampleItem::weight).sum();
            assertThat(weights)
                    .isBetween(
                            sample.total() / 2,
                            sample.total() * 3 / 2 * sample.items().size());
        }
        SampleItem contract = sample.items().stream()
                .filter(item -> item.type().equals("acme:contract"))
                .findFirst()
                .orElseThrow();
        assertThat(contract.primaryPath()).startsWith("/Sites/legal/documentLibrary/Contracts/");
        assertThat(contract.properties()).containsKeys("cm:created", "cm:name", "acme:country");
    }

    private static NeutralSource location(String path, String nodeId) {
        return new NeutralSource(NeutralSource.Kind.LOCATION, path, null, nodeId, null, null);
    }
}
