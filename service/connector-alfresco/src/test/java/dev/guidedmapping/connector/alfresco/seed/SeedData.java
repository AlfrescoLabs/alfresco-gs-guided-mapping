package dev.guidedmapping.connector.alfresco.seed;

import static dev.guidedmapping.connector.alfresco.testing.AlfrescoRest.API;
import static dev.guidedmapping.connector.alfresco.testing.AlfrescoRest.json;

import dev.guidedmapping.connector.alfresco.DocumentFilter;
import dev.guidedmapping.connector.alfresco.testing.AlfrescoRest;
import dev.guidedmapping.connector.api.HttpResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Creates the seed data of the integration and end-to-end tests over the REST API: the acme model,
 * three sites, folders, 60 documents, tags, a category, a secondary child, a working copy and a
 * rendition. It then waits until the search index has all of it.
 */
public class SeedData {

    public static final int DOCUMENTS = 60;
    private static final Duration WAIT = Duration.ofMinutes(5);

    private final AlfrescoRest rest;
    private final Map<String, String> ids = new LinkedHashMap<>();

    public SeedData(AlfrescoRest rest) {
        this.rest = rest;
    }

    /** Node ids by name: folders (for example {@code finance/Invoices}) and the category {@code HR/Personnel}. */
    public Map<String, String> ids() {
        return ids;
    }

    public void run() {
        deployModel();
        String legal = site("legal");
        String finance = site("finance");
        String hr = site("hr");
        String contracts = folder(legal, "Contracts", "legal/Contracts");
        String y2024 = folder(contracts, "2024", "legal/Contracts/2024");
        String q1 = folder(y2024, "Q1", "legal/Contracts/2024/Q1");
        folder(q1, "Signed", "legal/Contracts/2024/Q1/Signed");
        String invoices = folder(finance, "Invoices", "finance/Invoices");
        String staff = folder(hr, "Staff", "hr/Staff");
        String personnel = category();

        String firstContract = null;
        for (int n = 1; n <= 30; n++) {
            ObjectNode props = json();
            props.put("acme:contractType", "Service");
            props.put("acme:counterparty", "Acme Partner " + n);
            props.put("acme:effectiveDate", String.format("2024-01-%02d", n % 28 + 1));
            props.put("acme:status", "Active");
            props.put("acme:country", n <= 18 ? "ES" : "FR");
            props.put("cm:author", "Ana");
            String id = document(contracts, "contract-" + n + ".txt", "acme:contract", props, List.of());
            if (n <= 10) {
                tag(id, "signed");
            }
            if (firstContract == null) {
                firstContract = id;
            }
        }
        for (int n = 1; n <= 20; n++) {
            ObjectNode props = json();
            props.put("acme:vendor", "Vendor " + n);
            props.put("acme:amount", 100.0 * n);
            props.put("acme:invoiceDate", String.format("2024-02-%02d", n));
            props.put("acme:country", "ES");
            props.put("cm:author", "Ben");
            String id = document(invoices, "invoice-" + n + ".txt", "acme:invoice", props, List.of());
            if (n <= 5) {
                tag(id, "urgent");
            }
        }
        for (int n = 1; n <= 10; n++) {
            ObjectNode props = json();
            props.putArray("cm:categories").add("workspace://SpacesStore/" + personnel);
            props.put("cm:author", "Cara");
            document(staff, "staff-" + n + ".txt", "cm:content", props, List.of("cm:generalclassifiable"));
        }
        ObjectNode link = json();
        link.put("childId", firstContract).put("assocType", "cm:contains");
        rest.post(API + "/nodes/" + invoices + "/secondary-children", link);
        checkOut(firstContract);
        ObjectNode rendition = json();
        rendition.put("id", "doclib");
        rest.postRaw(API + "/nodes/" + firstContract + "/renditions", rendition);
        waitForIndex(staff, invoices, personnel);
    }

    private void deployModel() {
        JsonNode models = rest.get(API + "/nodes/-root-", Map.of("relativePath", "Data Dictionary/Models"));
        String modelsId = models.path("entry").path("id").asText();
        ObjectNode node = json();
        node.put("name", "acme-model.xml").put("nodeType", "cm:dictionaryModel");
        String id = rest.post(API + "/nodes/" + modelsId + "/children", node)
                .path("entry")
                .path("id")
                .asText();
        try (InputStream input = SeedData.class.getResourceAsStream("/seed/acme-model.xml")) {
            upload(id, "text/xml", input.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ObjectNode active = json();
        active.putObject("properties").put("cm:modelActive", true);
        rest.put(API + "/nodes/" + id, active);
    }

    private String site(String id) {
        ObjectNode site = json();
        site.put("id", id).put("title", id).put("visibility", "PUBLIC");
        rest.post(API + "/sites", site);
        return rest.get(API + "/sites/" + id + "/containers/documentLibrary", Map.of())
                .path("entry")
                .path("id")
                .asText();
    }

    private String folder(String parent, String name, String key) {
        ObjectNode node = json();
        node.put("name", name).put("nodeType", "cm:folder");
        String id = rest.post(API + "/nodes/" + parent + "/children", node)
                .path("entry")
                .path("id")
                .asText();
        ids.put(key, id);
        return id;
    }

    private String category() {
        String hr = rest.post(API + "/categories/-root-/subcategories", List.of(Map.of("name", "HR")))
                .path("entry")
                .path("id")
                .asText();
        String personnel = rest.post(API + "/categories/" + hr + "/subcategories", List.of(Map.of("name", "Personnel")))
                .path("entry")
                .path("id")
                .asText();
        ids.put("HR", hr);
        ids.put("HR/Personnel", personnel);
        return personnel;
    }

    private String document(String parent, String name, String type, ObjectNode properties, List<String> aspects) {
        ObjectNode node = json();
        node.put("name", name).put("nodeType", type);
        node.set("properties", properties);
        if (!aspects.isEmpty()) {
            aspects.forEach(node.putArray("aspectNames")::add);
        }
        String id = rest.post(API + "/nodes/" + parent + "/children", node)
                .path("entry")
                .path("id")
                .asText();
        upload(id, "text/plain", ("Seed document " + name).getBytes(StandardCharsets.UTF_8));
        return id;
    }

    private void upload(String id, String contentType, byte[] content) {
        HttpResult result = rest.http()
                .sendRaw("PUT", API + "/nodes/" + id + "/content", contentType, content, Duration.ofSeconds(60));
        if (!result.isSuccess()) {
            throw new IllegalStateException(
                    "Upload to " + id + " returned " + result.status() + ": " + result.bodyText());
        }
    }

    private void tag(String id, String tag) {
        rest.post(API + "/nodes/" + id + "/tags", List.of(Map.of("tag", tag)));
    }

    private void checkOut(String id) {
        String form = "cmisaction=checkOut&objectId=" + URLEncoder.encode(id, StandardCharsets.UTF_8);
        HttpResult result = rest.http()
                .sendRaw(
                        "POST",
                        "/alfresco/api/-default-/public/cmis/versions/1.1/browser/root",
                        "application/x-www-form-urlencoded",
                        form.getBytes(StandardCharsets.UTF_8),
                        Duration.ofSeconds(60));
        if (!result.isSuccess()) {
            throw new IllegalStateException("Check-out returned " + result.status() + ": " + result.bodyText());
        }
    }

    private void waitForIndex(String staff, String invoices, String personnel) {
        String seeded =
                "TYPE:\"acme:contract\" OR TYPE:\"acme:invoice\" OR ANCESTOR:\"workspace://SpacesStore/" + staff + "\"";
        // All counts use the document filter, which excludes the working copy (it carries the tags of its original).
        waitForCount("seeded documents", DocumentFilter.and(seeded), DOCUMENTS);
        waitForCount("documents tagged signed", DocumentFilter.and("TAG:\"signed\""), 10);
        waitForCount(
                "documents in HR/Personnel",
                DocumentFilter.and("PATH:\"/cm:categoryRoot/cm:generalclassifiable/cm:HR/cm:Personnel//member\""),
                10);
        waitForCount("working copies", "ASPECT:\"cm:workingcopy\"", 1);
        String ancestor = DocumentFilter.and("ANCESTOR:\"workspace://SpacesStore/" + invoices + "\"");
        Instant end = Instant.now().plus(WAIT);
        long previous = -1;
        while (Instant.now().isBefore(end)) {
            long current = rest.count(ancestor);
            if (current == previous) {
                return;
            }
            previous = current;
            sleep(Duration.ofSeconds(10));
        }
        throw new IllegalStateException("finance/Invoices count did not settle (last " + previous + ")");
    }

    private void waitForCount(String what, String query, long expected) {
        Instant end = Instant.now().plus(WAIT);
        long last = -1;
        while (Instant.now().isBefore(end)) {
            try {
                last = rest.count(query);
                if (last == expected) {
                    return;
                }
            } catch (RuntimeException ignored) {
                // The index may not be ready yet; try again.
            }
            sleep(Duration.ofSeconds(3));
        }
        throw new IllegalStateException(
                "Timed out waiting for " + expected + " " + what + " (last count " + last + ")");
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
