package dev.guidedmapping.connector.alfresco.it;

import dev.guidedmapping.connector.alfresco.seed.SeedData;
import dev.guidedmapping.connector.alfresco.testing.AlfrescoRest;
import dev.guidedmapping.connector.alfresco.testing.JdkRepositoryHttp;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * The Alfresco test stack (repository, PostgreSQL, ActiveMQ, Transform Core AIO, Search Services). One stack per version is started
 * once per JVM, seeded, and shared by all integration tests. Starting another version stops the
 * running one first.
 */
public final class AlfrescoStack {

    private static final Logger LOG = LoggerFactory.getLogger(AlfrescoStack.class);
    private static final String SECRET = "gm-it-secret";
    private static final String REPOSITORY_OPTS = String.join(
            " ",
            "-Xms1g -Xmx2g",
            "-Ddb.driver=org.postgresql.Driver -Ddb.username=alfresco -Ddb.password=alfresco",
            "-Ddb.url=jdbc:postgresql://postgres:5432/alfresco",
            "-Dindex.subsystem.name=solr6 -Dsolr.host=solr6 -Dsolr.port=8983",
            "-Dsolr.secureComms=secret -Dsolr.sharedSecret=" + SECRET,
            // Quoted: catalina.sh evaluates JAVA_OPTS, and the parentheses break it without quotes.
            "-Dmessaging.broker.url=\"failover:(nio://activemq:61616)?timeout=3000\"",
            "-DlocalTransform.core-aio.url=http://transform-core-aio:8090/",
            "-Dcsrf.filter.enabled=false -Dsample.site.disabled=true");

    /** The default metadata keystore of the image, as in the official Alfresco Community Compose files. */
    private static final String KEYSTORE_OPTS = String.join(
            " ",
            "-Dencryption.keystore.type=JCEKS",
            "-Dencryption.cipherAlgorithm=DESede/CBC/PKCS5Padding",
            "-Dencryption.keyAlgorithm=DESede",
            "-Dencryption.keystore.location=/usr/local/tomcat/shared/classes/alfresco/extension/keystore/keystore",
            "-Dmetadata-keystore.password=mp6yc0UD9e",
            "-Dmetadata-keystore.aliases=metadata",
            "-Dmetadata-keystore.metadata.password=oKIWzVdEdA",
            "-Dmetadata-keystore.metadata.algorithm=DESede");

    private static AlfrescoStack running;

    private final String version;
    private final Network network = Network.newNetwork();
    private final List<GenericContainer<?>> containers;
    private final GenericContainer<?> repository;
    private final GenericContainer<?> solr;
    private Map<String, String> seedIds;

    private AlfrescoStack(String version) {
        this.version = version;
        GenericContainer<?> postgres = container("postgres:16", "postgres")
                .withEnv("POSTGRES_DB", "alfresco")
                .withEnv("POSTGRES_USER", "alfresco")
                .withEnv("POSTGRES_PASSWORD", "alfresco");
        GenericContainer<?> activemq = container("alfresco/alfresco-activemq:5.18.7-jre17-rockylinux8", "activemq");
        GenericContainer<?> transform = container("alfresco/alfresco-transform-core-aio:5.5.0", "transform-core-aio")
                .withEnv("JAVA_OPTS", "-XX:MinRAMPercentage=50 -XX:MaxRAMPercentage=80");
        repository = container("alfresco/alfresco-content-repository-community:" + version, "alfresco")
                .withEnv("JAVA_OPTS", REPOSITORY_OPTS)
                .withEnv("JAVA_TOOL_OPTIONS", KEYSTORE_OPTS)
                .withExposedPorts(8080)
                .waitingFor(Wait.forHttp("/alfresco/api/-default-/public/alfresco/versions/1/people/-me-")
                        .forPort(8080)
                        .withBasicCredentials("admin", "admin")
                        .forStatusCode(200)
                        .withStartupTimeout(Duration.ofMinutes(8)));
        solr = container("alfresco/alfresco-search-services:2.0.24", "solr6")
                .withEnv("SOLR_ALFRESCO_HOST", "alfresco")
                .withEnv("SOLR_ALFRESCO_PORT", "8080")
                .withEnv("SOLR_SOLR_HOST", "solr6")
                .withEnv("SOLR_SOLR_PORT", "8983")
                .withEnv("SOLR_CREATE_ALFRESCO_DEFAULTS", "alfresco,archive")
                .withEnv("ALFRESCO_SECURE_COMMS", "secret")
                .withEnv("JAVA_TOOL_OPTIONS", "-Dalfresco.secureComms.secret=" + SECRET)
                .withExposedPorts(8983);
        containers = List.of(postgres, activemq, transform, repository, solr);
    }

    private GenericContainer<?> container(String image, String alias) {
        return new GenericContainer<>(image).withNetwork(network).withNetworkAliases(alias);
    }

    /** The seeded stack of a version; stops another running version first. */
    public static synchronized AlfrescoStack get(String version) {
        if (running != null && running.version.equals(version)) {
            return running;
        }
        if (running != null) {
            running.stop();
        }
        AlfrescoStack stack = new AlfrescoStack(version);
        stack.start();
        running = stack;
        return stack;
    }

    private void start() {
        Instant begin = Instant.now();
        LOG.info("Starting Alfresco {} test stack", version);
        containers.forEach(GenericContainer::start);
        waitForSolrCores();
        SeedData seed = new SeedData(rest());
        seed.run();
        seedIds = Map.copyOf(seed.ids());
        LOG.info(
                "Alfresco {} test stack ready and seeded in {} s",
                version,
                Duration.between(begin, Instant.now()).toSeconds());
    }

    private void stop() {
        for (int i = containers.size() - 1; i >= 0; i--) {
            containers.get(i).stop();
        }
        network.close();
    }

    private void waitForSolrCores() {
        HttpClient client = HttpClient.newHttpClient();
        URI cores = URI.create("http://" + solr.getHost() + ":" + solr.getMappedPort(8983)
                + "/solr/admin/cores?action=STATUS&wt=json");
        Instant end = Instant.now().plus(Duration.ofMinutes(5));
        while (Instant.now().isBefore(end)) {
            try {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(cores)
                                .header("X-Alfresco-Search-Secret", SECRET)
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200
                        && response.body().contains("\"alfresco\"")
                        && response.body().contains("\"archive\"")) {
                    return;
                }
            } catch (Exception ignored) {
                // Solr is still starting.
            }
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("Solr cores did not start");
    }

    public String version() {
        return version;
    }

    public URI baseUrl() {
        return URI.create("http://" + repository.getHost() + ":" + repository.getMappedPort(8080));
    }

    public JdkRepositoryHttp http() {
        return new JdkRepositoryHttp(baseUrl(), "admin", "admin");
    }

    public AlfrescoRest rest() {
        return new AlfrescoRest(http());
    }

    /** Node ids of the seed: folders such as {@code finance/Invoices} and the category {@code HR/Personnel}. */
    public Map<String, String> seedIds() {
        return seedIds;
    }
}
