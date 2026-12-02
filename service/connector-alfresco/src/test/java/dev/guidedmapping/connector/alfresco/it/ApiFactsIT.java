package dev.guidedmapping.connector.alfresco.it;

import static dev.guidedmapping.connector.alfresco.testing.AlfrescoRest.API;
import static dev.guidedmapping.connector.alfresco.testing.AlfrescoRest.SEARCH;
import static dev.guidedmapping.connector.alfresco.testing.AlfrescoRest.json;
import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.alfresco.DocumentFilter;
import dev.guidedmapping.connector.alfresco.testing.AlfrescoRest;
import dev.guidedmapping.connector.api.HttpResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks the Alfresco behaviours that the connector relies on, on each version, and records which
 * method works in {@code target/alfresco-api-facts.md} of this module.
 */
class ApiFactsIT {

    private static final Path FACTS = Path.of("target/alfresco-api-facts.md");

    record Fact(String name, boolean primaryWorks, String method) {}

    @ParameterizedTest
    @ArgumentsSource(AlfrescoVersions.class)
    void facts(String version) throws IOException {
        AlfrescoStack stack = AlfrescoStack.get(version);
        AlfrescoRest rest = stack.rest();
        List<Fact> facts = new ArrayList<>();

        facts.add(categoryTree(rest));
        facts.add(highestDbid(rest));
        facts.add(tokenisation(rest));
        facts.add(countOnly(rest));
        facts.add(typeDetails(rest));
        facts.add(filterNames(rest));
        facts.add(noSampleSite(rest));
        facts.add(secondaryChildren(rest, stack.seedIds().get("finance/Invoices")));
        facts.add(dbidRange(rest));
        facts.add(databaseAnswers(rest));

        write(version, facts);
        for (Fact fact : facts) {
            assertThat(fact.method()).as(fact.name()).doesNotStartWith("FAILED");
        }
    }

    private Fact categoryTree(AlfrescoRest rest) {
        HttpResult primary = rest.getRaw(API + "/categories/-root-/subcategories", Map.of("maxItems", "100"));
        if (primary.isSuccess()
                && AlfrescoRest.MAPPER
                        .readTree(primary.body())
                        .path("list")
                        .path("entries")
                        .isArray()) {
            return new Fact("Category tree", true, "Categories API");
        }
        long count = rest.count("TYPE:\"cm:category\" AND PATH:\"/cm:categoryRoot/cm:generalclassifiable//*\"");
        return new Fact("Category tree", false, count > 0 ? "search fallback" : "FAILED: no category found");
    }

    private Fact highestDbid(AlfrescoRest rest) {
        ObjectNode body = json();
        body.putObject("query").put("query", DocumentFilter.QUERY).put("language", "afts");
        body.putObject("paging").put("maxItems", 1).put("skipCount", 0);
        body.putArray("include").add("properties");
        body.putArray("sort")
                .addObject()
                .put("type", "FIELD")
                .put("field", "DBID")
                .put("ascending", false);
        HttpResult sorted = rest.postRaw(SEARCH, body);
        if (sorted.isSuccess()) {
            JsonNode entry = AlfrescoRest.MAPPER
                    .readTree(sorted.body())
                    .path("list")
                    .path("entries")
                    .path(0)
                    .path("entry");
            if (entry.path("properties").has("sys:node-dbid")) {
                return new Fact("Highest DBID", true, "sort by DBID, sys:node-dbid present");
            }
        }
        ObjectNode stats = json();
        stats.putObject("query").put("query", DocumentFilter.QUERY).put("language", "afts");
        stats.putObject("paging").put("maxItems", 1).put("skipCount", 0);
        stats.putArray("stats").addObject().put("field", "DBID").put("label", "dbid");
        HttpResult statsResult = rest.postRaw(SEARCH, stats);
        if (statsResult.isSuccess()) {
            for (JsonNode facet : AlfrescoRest.MAPPER
                    .readTree(statsResult.body())
                    .path("list")
                    .path("context")
                    .path("facets")) {
                for (JsonNode metric : facet.path("buckets").path(0).path("metrics")) {
                    if ("max".equals(metric.path("type").asText())
                            && metric.path("value").path("max").isNumber()) {
                        return new Fact("Highest DBID", false, "stats facet max (sort gives no sys:node-dbid)");
                    }
                }
            }
        }
        return new Fact(
                "Highest DBID",
                false,
                "offset fallback (sort: " + sorted.status() + ", stats: " + statsResult.status() + ")");
    }

    /** The sample's range query. {@code DBID:[a TO b]} gives a Solr error; the property form works. */
    private Fact dbidRange(AlfrescoRest rest) {
        ObjectNode body = json();
        body.putObject("query")
                .put("query", DocumentFilter.and("sys:node-dbid:[1 TO 1000000000]"))
                .put("language", "afts");
        body.putObject("paging").put("maxItems", 1).put("skipCount", 0);
        HttpResult result = rest.postRaw(SEARCH, body);
        boolean works = result.isSuccess()
                && AlfrescoRest.MAPPER
                                .readTree(result.body())
                                .path("list")
                                .path("pagination")
                                .path("totalItems")
                                .asLong()
                        > 0;
        return new Fact("DBID range query", works, works ? "sys:node-dbid:[a TO b]" : "FAILED " + result.status());
    }

    /** Without a Solr-only part (here a DBID sort), a simple query may be answered from the database. */
    private Fact databaseAnswers(AlfrescoRest rest) {
        ObjectNode plain = json();
        plain.putObject("query").put("query", DocumentFilter.QUERY).put("language", "afts");
        plain.putObject("paging").put("maxItems", 1).put("skipCount", 0);
        ObjectNode sorted = plain.deepCopy();
        sorted.putArray("sort")
                .addObject()
                .put("type", "FIELD")
                .put("field", "DBID")
                .put("ascending", true);
        long plainTotal = total(rest.post(SEARCH, plain));
        JsonNode sortedResponse = rest.post(SEARCH, sorted);
        long sortedTotal = total(sortedResponse);
        boolean solr = sortedResponse.path("list").path("context").has("consistency");
        return new Fact(
                "Plain query answered by the index",
                plainTotal == sortedTotal,
                (solr ? "DBID sort uses the index" : "FAILED DBID sort not on the index") + " (plain " + plainTotal
                        + ", sorted " + sortedTotal + ")");
    }

    private static long total(JsonNode response) {
        return response.path("list").path("pagination").path("totalItems").asLong();
    }

    private Fact tokenisation(AlfrescoRest rest) {
        String models = rest.get(API + "/nodes/-root-", Map.of("relativePath", "Data Dictionary/Models"))
                .path("entry")
                .path("id")
                .asText();
        for (JsonNode child : rest.get(API + "/nodes/" + models + "/children", Map.of("maxItems", "100"))
                .path("list")
                .path("entries")) {
            String id = child.path("entry").path("id").asText();
            HttpResult content = rest.getRaw(API + "/nodes/" + id + "/content", Map.of());
            String xml = new String(content.body(), StandardCharsets.UTF_8);
            if (content.isSuccess() && xml.contains("acme:country")) {
                boolean found = xml.replaceAll("\\s+", "").contains("<propertyname=\"acme:country\">")
                        && xml.contains("<tokenised>false</tokenised>");
                return new Fact(
                        "Index tokenisation",
                        found,
                        found ? "model XML from Data Dictionary/Models" : "FAILED: tokenised not found");
            }
        }
        return new Fact("Index tokenisation", false, "treat text as tokenised (model XML not readable)");
    }

    private Fact countOnly(AlfrescoRest rest) {
        ObjectNode body = json();
        body.putObject("query").put("query", DocumentFilter.QUERY).put("language", "afts");
        body.putObject("paging").put("maxItems", 0).put("skipCount", 0);
        HttpResult result = rest.postRaw(SEARCH, body);
        if (result.isSuccess()
                && AlfrescoRest.MAPPER
                        .readTree(result.body())
                        .path("list")
                        .path("pagination")
                        .has("totalItems")) {
            return new Fact("Count-only search", true, "maxItems 0");
        }
        return new Fact("Count-only search", false, "maxItems 1 (maxItems 0 gave " + result.status() + ")");
    }

    private Fact typeDetails(AlfrescoRest rest) {
        HttpResult result = rest.getRaw(API + "/types", Map.of("include", "properties", "maxItems", "1000"));
        if (result.isSuccess()) {
            for (JsonNode entry :
                    AlfrescoRest.MAPPER.readTree(result.body()).path("list").path("entries")) {
                JsonNode type = entry.path("entry");
                if (type.path("id").asText().equals("acme:contract")) {
                    boolean details = type.path("properties").isArray() && type.has("mandatoryAspects");
                    return new Fact(
                            "Type and aspect details in lists",
                            details,
                            details ? "list with include=properties" : "per-item calls (list has no details)");
                }
            }
        }
        HttpResult single = rest.getRaw(API + "/types/acme:contract", Map.of());
        return new Fact(
                "Type and aspect details in lists",
                false,
                single.isSuccess() ? "per-item calls" : "FAILED: types API " + single.status());
    }

    private Fact filterNames(AlfrescoRest rest) {
        List<String> missing = new ArrayList<>();
        for (String type : List.of("cm:thumbnail", "fm:post")) {
            if (!rest.getRaw(API + "/types/" + type, Map.of()).isSuccess()) {
                missing.add(type);
            }
        }
        for (String aspect : List.of("sys:hidden", "cm:workingcopy")) {
            if (!rest.getRaw(API + "/aspects/" + aspect, Map.of()).isSuccess()) {
                missing.add(aspect);
            }
        }
        return new Fact(
                "Filter names",
                missing.isEmpty(),
                missing.isEmpty() ? "all four names exist" : "FAILED: missing " + missing);
    }

    private Fact noSampleSite(AlfrescoRest rest) {
        int status = rest.getRaw(API + "/sites/swsdp", Map.of()).status();
        return new Fact(
                "No sample site", status == 404, status == 404 ? "no site swsdp" : "FAILED: swsdp returned " + status);
    }

    private Fact secondaryChildren(AlfrescoRest rest, String invoices) {
        long count = rest.count(DocumentFilter.and("ANCESTOR:\"workspace://SpacesStore/" + invoices + "\""));
        if (count == 21) {
            return new Fact(
                    "Secondary children in ANCESTOR counts", true, "21: linked documents are counted; keep the note");
        }
        if (count == 20) {
            return new Fact(
                    "Secondary children in ANCESTOR counts",
                    false,
                    "20: linked documents are not counted; set SECONDARY_CHILDREN_NOTE=false");
        }
        return new Fact("Secondary children in ANCESTOR counts", false, "FAILED: unexpected count " + count);
    }

    private static synchronized void write(String version, List<Fact> facts) throws IOException {
        String header = "# Alfresco API facts\n\nResults of `ApiFactsIT` on the test stack. "
                + "The connector tries the methods in a fixed order at run time; this file records which one works on each version.\n";
        String existing = Files.exists(FACTS) ? Files.readString(FACTS) : header;
        StringBuilder section = new StringBuilder("\n## Alfresco Community " + version
                + "\n\n| Fact | Primary method works | Method used |\n| --- | --- | --- |\n");
        for (Fact fact : facts) {
            section.append("| ")
                    .append(fact.name())
                    .append(" | ")
                    .append(fact.primaryWorks() ? "yes" : "no")
                    .append(" | ")
                    .append(fact.method())
                    .append(" |\n");
        }
        String marker = "\n## Alfresco Community " + version + "\n";
        int start = existing.indexOf(marker);
        String updated;
        if (start < 0) {
            updated = existing.stripTrailing() + "\n" + section;
        } else {
            int next = existing.indexOf("\n## ", start + marker.length());
            updated = existing.substring(0, start) + section + (next < 0 ? "" : existing.substring(next));
        }
        Files.writeString(FACTS, updated.stripTrailing() + "\n");
    }
}
